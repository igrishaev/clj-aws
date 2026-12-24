(ns clj-aws.s3
  (:require
   [clj-aws.impl.s3 :as s3]
   [clj-aws.impl.util :as util]
   [clj-aws.impl.proto :as proto])
  (:import
   (java.io File)
   (java.net URI)
   (software.amazon.awssdk.core.async AsyncRequestBody
                                      AsyncResponseTransformer)
   (software.amazon.awssdk.core.sync RequestBody
                                     ResponseTransformer)
   (software.amazon.awssdk.regions Region)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3ClientBuilder
                                       S3AsyncClient
                                       S3AsyncClientBuilder)
   (software.amazon.awssdk.auth.credentials AwsBasicCredentials
                                            AwsSessionCredentials
                                            StaticCredentialsProvider)
   (software.amazon.awssdk.services.s3.model PutObjectRequest)))

(set! *warn-on-reflection* true)

(defn client

  ([accessKey secretKey]
   (client {:accessKey accessKey
            :secretKey secretKey}))

  ([accessKey secretKey sessionToken]
   (client {:accessKey accessKey
            :secretKey secretKey
            :sessionToken sessionToken}))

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
            apiCallBufferSizeInBytes]}]

   (let [creds
         (cond
           (and accessKey secretKey sessionToken)
           (AwsSessionCredentials/create accessKey
                                         secretKey
                                         sessionToken)
           (and accessKey secretKey)
           (AwsBasicCredentials/create accessKey
                                       secretKey))

         provider
         (when creds
           (StaticCredentialsProvider/create creds))

         conf-params
         (util/capture retryStrategy
                       maxAttempts
                       headers
                       apiCallTimeout
                       apiCallAttemptTimeout)

         ;; TODO
         ;; configuration
         ;; (s3/->ClientOverrideConfiguration conf-params)

         mp-params
         (util/capture thresholdInBytes
                       minimumPartSizeInBytes
                       apiCallBufferSizeInBytes)

         ;; TODO
         ;; mp-configuration
         ;; (s3/->MultipartConfiguration mp-params)


         ]

     (cond-> (if async?
               (S3AsyncClient/builder)
               (S3Client/builder))

       provider
       (s3/call-builder credentialsProvider provider)

       region
       (s3/call-builder region (Region/of region))

       endpoint
       (s3/call-builder endpointOverride (URI/create endpoint))

       ;; TODO
       ;; configuration
       ;; (s3/call-builder overrideConfiguration configuration)

       (and (some? multipartEnabled) async?)
       (s3/call-builder-async multipartEnabled multipartEnabled)

       ;; TODO
       ;; (and (some? multipartEnabled) async?)
       ;; (s3/call-builder-async multipartConfiguration mp-configuration)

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
      (let [transformer (AsyncResponseTransformer/toBytes)]
        (s3/call-client-async s3 getObject request transformer))
      (let [transformer (ResponseTransformer/toBytes)]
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
      (let [transformer (AsyncResponseTransformer/toBlockingInputStream)]
        (s3/call-client-async s3 getObject request transformer))
      (let [transformer
            (if timeout
              (ResponseTransformer/toInputStream (s3/->Duration timeout))
              (ResponseTransformer/toInputStream))]
        (s3/call-client-sync s3 getObject request transformer)))))

(defn getObjectAsFile
  [s3 bucket key file & [opt]]
  (let [request
        (-> opt
            (s3/with-bucket bucket)
            (s3/with-key key)
            (s3/->GetObjectRequest))]
    (if (proto/async? s3)
      (let [transformer (AsyncResponseTransformer/toFile (s3/->File file))]
        (s3/call-client-async s3 getObject request transformer))
      (let [transformer (ResponseTransformer/toFile (s3/->File file))]
        (s3/call-client-sync s3 getObject request transformer)))))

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
      (let [request-body (s3/->AsyncRequestBody body contentLength charset)]
        (s3/call-client-async s3 putObject request request-body))
      (let [request-body (s3/->RequestBody body contentLength charset)]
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

(defn listObjectsV2Paginator [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->ListObjectsV2Request))]
    (s3/call-client s3 listObjectsV2Paginator request)))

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
    (s3/call-client s3 listBucketsPaginator request)))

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


;; presign URL
;; set http client
