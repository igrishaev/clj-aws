(ns clj-aws.s3
  "
  A number of top-level functions wrapping major S3 API
  endpoints. Both S3Client and S3AsyncClient classes supported.
  Naming rules follow the official Java doc, e.g. headObject,
  putObject, accessKey and so one can find them easily.

  The client is created with either `client` or `with-client`
  forms. The API functions accept both S3Client and S3AsyncClient
  instances and branch using internal macros. The S3AsyncClient
  returns a `CompletableFuture` instance with its content
  coerced to `Clojure`.

  Usage:

  (s3/with-client [s3 {:accessKey ...
                       :secretKey ...
                       :sessionToken ...
                       :region ...
                       :retryStrategy :adaptive
                       :maxAttempts 16
                       :apiCallTimeout 5000
                       :apiCallAttemptTimeout 10000
                       :multipartEnabled true
                       :thresholdInBytes (* 8 1024 1024)
                       :minimumPartSizeInBytes 16
                       :apiCallBufferSizeInBytes (* 8 1024 1024)}]
    (s3/listBuckets s3))

  See docstrings and comments below.
  "
  (:require
   [clj-aws.impl.s3 :as s3]
   [clj-aws.impl.fut :as fut]
   [clj-aws.impl.util :as util :refer [error!]]
   [clj-aws.impl.proto :as proto])
  (:import
   (java.io File)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3AsyncClient)))

(set! *warn-on-reflection* true)

(defn client
  "
  Build a client instance from a config map. Provides
  a number of forms for such common cases like:

  - public/secret keys + region
  - public/secret/token + region
  - a map of options for detailed control

  Supported options:

  | name                     | type          | default   | comment                                          |
  |--------------------------+---------------+-----------+--------------------------------------------------|
  | async?                   | bool          | false     | whether produce an async client                  |
  | accessKey                | string        |           | a public key to be set explicitly                |
  | secretKey                | string        |           | a secret key to be set explicitly                |
  | sessionToken             | string        |           | a session token to be set explicitly             |
  | region                   | string/Region |           | a region, gets coerced to Region                 |
  | endpoint                 | string/URI    |           | a custom endpoint for S3-compatible services     |
  |                          |               |           | like MinIO or Docker, e.g. http://localhost:9090 |
  | forcePathStyle           |               |           |                                                  |
  | retryStrategy            | keyword       | :adaptive |                                                  |
  | maxAttempts              |               |           |                                                  |
  | headers                  |               |           |                                                  |
  | apiCallTimeout           |               |           |                                                  |
  | apiCallAttemptTimeout    |               |           |                                                  |
  | multipartEnabled         | bool          | true      |                                                  |
  | thresholdInBytes         |               |           |                                                  |
  | minimumPartSizeInBytes   |               |           |                                                  |
  | apiCallBufferSizeInBytes |               |           |                                                  |

  "

  ([accessKey secretKey region]
   (client {:accessKey accessKey
            :secretKey secretKey
            :region region}))

  ([accessKey secretKey sessionToken region]
   (client {:accessKey accessKey
            :secretKey secretKey
            :sessionToken sessionToken
            :region region}))

  ([{:keys [async?

            ;; main
            accessKey
            secretKey
            sessionToken
            region
            endpoint

            ;; misc
            forcePathStyle

            ;; config override
            retryStrategy
            maxAttempts
            headers
            apiCallTimeout
            apiCallAttemptTimeout

            ;; multipart
            multipartEnabled
            thresholdInBytes
            minimumPartSizeInBytes
            apiCallBufferSizeInBytes]

     ;; defaults
     :or {retryStrategy :adaptive
          multipartEnabled true}}]

   (let [creds
         (cond
           (and accessKey secretKey sessionToken)
           (s3/->AwsCredentials accessKey secretKey sessionToken)

           (and accessKey secretKey)
           (s3/->AwsCredentials accessKey secretKey))

         provider
         (when creds
           (s3/->AwsCredentialsProvider creds))

         client-config-params
         (util/capture retryStrategy
                       maxAttempts
                       headers
                       apiCallTimeout
                       apiCallAttemptTimeout)

         client-config
         (s3/->ClientOverrideConfiguration client-config-params)

         mp-config-params
         (util/capture thresholdInBytes
                       minimumPartSizeInBytes
                       apiCallBufferSizeInBytes)

         mp-config
         (s3/->MultipartConfiguration mp-config-params)]

     (cond-> (if async?
               (S3AsyncClient/builder)
               (S3Client/builder))

       provider
       (s3/call-builder credentialsProvider provider)

       region
       (s3/call-builder region (s3/->Region region))

       endpoint
       (s3/call-builder endpointOverride (s3/->URI endpoint))

       client-config
       (s3/call-builder overrideConfiguration client-config)

       (and (some? multipartEnabled) async?)
       (s3/call-builder-async multipartEnabled multipartEnabled)

       (and async? multipartEnabled)
       (s3/call-builder-async multipartConfiguration mp-config)

       (some? forcePathStyle)
       (s3/call-builder forcePathStyle forcePathStyle)

       :finally
       (s3/call-builder build)))))

(defmacro with-client [[bind opt] & body]
  `(let [~bind (client ~opt)]
     (try
       ~@body
       (finally
         (s3/call-client ~bind ~'close)))))

(defn headObject
  [s3 bucket key & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->HeadObjectRequest))]
    (s3/call-client s3 headObject request)))

(defn getObjectAsBytes
  [s3 bucket key & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->GetObjectRequest))]
    (if (proto/async? s3)
      (let [transformer (s3/->AsyncResponseTransformer :toBytes)]
        (s3/call-client-async s3 getObject request transformer))
      (let [transformer (s3/->ResponseTransformer :toBytes)]
        (s3/call-client-sync s3 getObject request transformer)))))

(defn getObjectAsStream
  [s3 bucket key & [opt]]
  (let [{:keys [timeout]}
        opt

        request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->GetObjectRequest))]

    (if (proto/async? s3)
      (let [transformer
            (s3/->AsyncResponseTransformer :toBlockingInputStream)]
        (s3/call-client-async s3 getObject request transformer))
      (let [transformer
            (s3/->ResponseTransformer :toInputStream timeout)]
        (s3/call-client-sync s3 getObject request transformer)))))

(defn getObjectAsFile
  [s3 bucket key file & [opt]]
  (let [request
        (-> opt
            (s3/with-bucket bucket)
            (s3/with-key key)
            (s3/->GetObjectRequest))

        file
        (s3/->File file)

        finalize
        (util/fn-once [data]
          (assoc data :content file))]

    (if (proto/async? s3)
      (let [transformer (s3/->AsyncResponseTransformer file)]
        (-> s3
            (s3/call-client-async getObject request transformer)
            (fut/then-fn finalize)))

      (with-open [out (s3/->OutputStream file)]
        (let [transformer (s3/->ResponseTransformer out)]
          (-> s3
              (s3/call-client-sync getObject request transformer)
              (finalize)))))))

(defn getObjectAsTempFile
  [s3 bucket key & [{:as opt
                     :keys [prefix
                            suffix
                            deleteOnExit]
                     :or {prefix "aws_"
                          suffix ".s3"
                          deleteOnExit false}}]]
  (let [file (File/createTempFile prefix suffix)]
    (when deleteOnExit
      (.deleteOnExit file))
    (getObjectAsFile s3 bucket key file opt)))

(defn putObject
  [s3 bucket key body & [{:as opt
                          :keys [charset
                                 contentLength]}]]
  (let [request
        (-> opt
            (s3/with-bucket bucket)
            (s3/with-key key)
            (s3/->PutObjectRequest))]
    (if (proto/async? s3)
      (let [request-body
            (s3/->AsyncRequestBody body contentLength charset)]
        (s3/call-client-async s3 putObject request request-body))
      (let [request-body
            (s3/->RequestBody body contentLength charset)]
        (s3/call-client-sync s3 putObject request request-body)))))

(defn listObjects [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->ListObjectsRequest))]
    (s3/call-client s3 listObjects request)))

(defn listObjectsV2 [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->ListObjectsV2Request))]
    (s3/call-client s3 listObjectsV2 request)))

(defn listObjectsV2Map [s3 bucket fn-response & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->ListObjectsV2Request))]
    (if (proto/async? s3)
      (s3/listObjectsV2Map__async s3 request fn-response)
      (let [response (s3/call-client-sync s3 listObjectsV2Paginator request)]
        (map fn-response response)))))

(defn listObjectsV2Paginator [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->ListObjectsV2Request))]
    (if (proto/async? s3)
      (error! "listObjectsV2Paginator is available in sync mode only")
      (s3/call-client s3 listObjectsV2Paginator request))))

(defn deleteObject [s3 bucket key & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->DeleteObjectRequest))]
    (s3/call-client s3 deleteObject request)))

(defn listBuckets [s3 & [opt]]
  (let [request (s3/->ListBucketsRequest opt)]
    (s3/call-client s3 listBuckets request)))

(defn listBucketsPaginator [s3 & [opt]]
  (let [request (s3/->ListBucketsRequest opt)]
    (if (proto/async? s3)
      (error! "listBucketsPaginator is available in sync mode only")
      (s3/call-client s3 listBucketsPaginator request))))

(defn listBucketsMap [s3 fn-response & [opt]]
  (let [request (s3/->ListBucketsRequest opt)]
    (if (proto/async? s3)
      (s3/listBucketsMap__async s3 request fn-response)
      (let [response (s3/call-client-sync s3 listBucketsPaginator request)]
        (map fn-response response)))))

(defn headBucket [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->HeadBucketRequest))]
    (s3/call-client s3 headBucket request)))

(defn deleteBucket [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->DeleteBucketRequest))]
    (s3/call-client s3 deleteBucket request)))

(defn createBucket [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->CreateBucketRequest))]
    (s3/call-client s3 createBucket request)))
