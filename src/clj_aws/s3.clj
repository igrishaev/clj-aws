(ns clj-aws.s3
  (:require
   [clj-aws.impl.s3 :as s3]
   [clj-aws.impl.util :as util :refer [error!]]
   [clj-aws.impl.proto :as proto])
  (:import
   (java.io File)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3AsyncClient)))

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

        ;;transformer
        #_
        (s3/->ResponseTransformer (s3/->File file))

        #_#_
        path
        (s3/->Path file)]

    (if (proto/async? s3)

      (let [
            transformer
            (s3/->AsyncResponseTransformer (s3/->Path file))
            ]
        (s3/call-client-async s3 getObject request
                              #_(s3/->Path file)
                              transformer))

      (with-open [out ;; TODO
                  #_
                  (Files/newOutputStream (s3/->Path file)
                                         (into-array java.nio.file.StandardOpenOption
                                                     [java.nio.file.StandardOpenOption/CREATE]))

                  (clojure.java.io/output-stream file)]
        (let [transformer (s3/->ResponseTransformer out)]
          (s3/call-client-sync s3 getObject request transformer)
          )
        )


      )



    #_
    (when (s3/path-exists? path)
      (error! "the path must not exist on disk: %s" file))

    #_
    (s3/call-client s3 getObject request transformer

                    #_path)))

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
;; future module
;; file transfer
;; better testing
;; test input stream nil len
;; file transfer
;; split on subprojects
;; test gzip stream/file
;; ->Coerce protocol
