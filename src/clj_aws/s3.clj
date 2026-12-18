(ns clj-aws.s3
  (:require
   [clj-aws.s3.impl :as impl]
   [clj-aws.proto :refer [->clj]])
  (:import
   (java.net URI)
   (software.amazon.awssdk.regions Region)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3ClientBuilder
                                       S3AsyncClient)
   (software.amazon.awssdk.auth.credentials AwsBasicCredentials
                                            AwsSessionCredentials
                                            StaticCredentialsProvider)))

(set! *warn-on-reflection* true)

(defn client ^S3Client [{:keys [accessKey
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

    (cond-> (S3Client/builder)

      provider ^S3ClientBuilder
      (.credentialsProvider provider)

      region ^S3ClientBuilder
      (.region (Region/of region))

      endpoint ^S3ClientBuilder
      (.endpointOverride (URI/create endpoint))

      :finally
      (.build))))

(defmacro with-client [[bind opt] & body]
  `(with-open [~bind (client ~opt)]
     ~@body))

(defn headObject [^S3Client s3 bucket key & [opt]]
  (let [request (-> opt
                    (impl/with-bucket bucket)
                    (impl/with-key key)
                    (impl/->head-object-request))]
    (-> s3 (.headObject request) ->clj)))

(defn getObject [^S3Client s3 bucket key & [opt]]
  (let [request (-> opt
                    (impl/with-bucket bucket)
                    (impl/with-key key)
                    (impl/->get-object-request))]
    (-> s3 (.getObject request) ->clj)))

(defn getObjectAsBytes
  ^bytes [^S3Client s3 bucket key & [opt]]
  (let [request (-> opt
                    (impl/with-bucket bucket)
                    (impl/with-key key)
                    (impl/->get-object-request))]
    (-> s3 (.getObjectAsBytes request) ->clj)))

(defn listBuckets [^S3Client s3 & [opt]]
  (let [request (impl/->list-buckets-requet opt)]
    (-> s3 (.listBuckets request) ->clj)))

(defn listBucketsPaginator [^S3Client s3]
  (-> s3 .listBucketsPaginator ->clj))

(defn headBucket [^S3Client s3 bucket & [opt]]
  (let [request (-> opt
                    (impl/with-bucket bucket)
                    (impl/->head-bucket-request))]
    (-> s3 (.headBucket request) ->clj)))

;; delete object
;; list object v1 v2
;; put object
;; delete bucket
;; create bucket
