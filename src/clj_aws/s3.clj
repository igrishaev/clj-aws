(ns clj-aws.s3
  (:require
   [clj-aws.impl.s3 :as s3]
   [clj-aws.proto :refer [->clj async?]])
  (:import
   (java.net URI)
   (software.amazon.awssdk.regions Region)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3ClientBuilder
                                       S3AsyncClient
                                       S3AsyncClientBuilder)
   (software.amazon.awssdk.auth.credentials AwsBasicCredentials
                                            AwsSessionCredentials
                                            StaticCredentialsProvider)))

(set! *warn-on-reflection* true)

(defn client ^S3AsyncClient [{:keys [accessKey
                                     secretKey
                                     sessionToken
                                     region
                                     endpoint]}]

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
          (StaticCredentialsProvider/create creds))]

    (cond-> (S3AsyncClient/builder)

      provider ^S3AsyncClientBuilder
      (.credentialsProvider provider)

      region ^S3AsyncClientBuilder
      (.region (Region/of region))

      endpoint ^S3AsyncClientBuilder
      (.endpointOverride (URI/create endpoint))

      :finally
      (.build))))

(defmacro with-client [[bind opt] & body]
  `(with-open [~bind (client ~opt)]
     ~@body))

(defn headObject
  "
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/S3Client.html#headObject(software.amazon.awssdk.services.s3.model.HeadObjectRequest)
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/model/HeadObjectRequest.html
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/model/HeadObjectResponse.html
  "
  [^S3Client s3 bucket key & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->head-object-request))]
    (-> s3 (.headObject request) ->clj)))

(defn getObject
  "
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/S3Client.html#getObject(software.amazon.awssdk.services.s3.model.GetObjectRequest)
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/model/GetObjectRequest.html
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/model/GetObjectResponse.html
  "
  [^S3Client s3 bucket key & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->get-object-request))]
    (-> s3 (.getObject request) ->clj)))

(defn putObject
  "
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/S3Client.html#putObject(software.amazon.awssdk.services.s3.model.PutObjectRequest,software.amazon.awssdk.core.sync.RequestBody)
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/model/PutObjectRequest.html
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/model/PutObjectResponse.html
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/core/sync/RequestBody.html
  "
  [^S3Client s3 bucket key body & [opt]]
  (let [{:keys [contentLength]}
        opt

        request-body
        (s3/->request-body body contentLength)

        request
        (-> opt
            (s3/with-bucket bucket)
            (s3/with-key key)
            (s3/->put-object-request))]

    (-> s3 (.putObject request request-body) ->clj)))

(defn getObjectAsBytes
  ^bytes [^S3Client s3 bucket key & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->get-object-request))]
    (-> s3 (.getObjectAsBytes request) ->clj)))

(defn listObjects [^S3Client s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->list-objects-request))]
    (-> s3 (.listObjects request) ->clj)))

(defmacro call [client method & args]
  `(let [client# ~client]
     (if (async? client#)
       (->clj (. ^S3AsyncClient client# ~method ~@args))
       (->clj (. ^S3Client      client# ~method ~@args)))))

(defn listBuckets [s3 & [opt]]
  (let [request (s3/->ListBucketsRequest opt)]
    (call s3 listBuckets request)))

(defn listBucketsPaginator [s3 & [opt]]
  (let [request (s3/->ListBucketsRequest opt)]
    (call s3 listBucketsPaginator request)))

(defn headBucket [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->HeadBucketRequest))]
    (call s3 headBucket request)))

;; retry policy
;; delete object
;; list object v2
;; delete bucket
;; create bucket
;; async client
