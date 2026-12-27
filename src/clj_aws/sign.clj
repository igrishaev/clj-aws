(ns clj-aws.sign
  (:require
   [clj-aws.impl.s3 :as s3]
   [clj-aws.impl.util :as util :refer [error!]]
   [clj-aws.impl.proto :as proto])
  (:import
   (software.amazon.awssdk.services.s3 S3Client)
   (software.amazon.awssdk.services.s3.presigner S3Presigner)))

(defn presigner
  (^S3Presigner [accessKey secretKey region]
   (presigner {:accessKey accessKey
               :secretKey secretKey
               :region region}))

  (^S3Presigner [accessKey secretKey sessionToken region]
   (presigner {:accessKey accessKey
               :secretKey secretKey
               :sessionToken sessionToken
               :region region}))

  (^S3Presigner
   [{:keys [accessKey
            secretKey
            sessionToken
            region
            endpoint

            ;; service config
            pathStyleAccessEnabled
            s3Client
            ;; and other...
            ] :as opt}]

   (let [creds
         (cond
           (and accessKey secretKey sessionToken)
           (s3/->AwsCredentials accessKey secretKey sessionToken)

           (and accessKey secretKey)
           (s3/->AwsCredentials accessKey secretKey))

         provider
         (when creds
           (s3/->AwsCredentialsProvider creds))

         service-config
         (s3/->S3Configuration opt)]

     (cond-> (S3Presigner/builder)

       provider
       (.credentialsProvider provider)

       region
       (.region (s3/->Region region))

       endpoint
       (.endpointOverride (s3/->URI endpoint))

       s3Client
       (.s3Client s3Client)

       service-config
       (.serviceConfiguration service-config)

       :finally
       (.build)))))

(defmacro with-presigner [[bind & args] & body]
  `(with-open [~bind (presigner ~@args)]
     ~@body))

(defn presignGetObject [presigner bucket key duration & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/with-duration duration)
                    (s3/->GetObjectPresignRequest))]
    (s3/call-presigner presigner presignGetObject request)))

(defn presignHeadObject [presigner bucket key duration & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/with-duration duration)
                    (s3/->HeadObjectPresignRequest))]
    (s3/call-presigner presigner presignHeadObject request)))

(defn presignDeleteObject [presigner bucket key duration & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/with-duration duration)
                    (s3/->DeleteObjectPresignRequest))]
    (s3/call-presigner presigner presignDeleteObject request)))

(defn presignHeadBucket [presigner bucket duration & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-duration duration)
                    (s3/->HeadBucketPresignRequest))]
    (s3/call-presigner presigner presignHeadBucket request)))

(defn presignPutObject [presigner bucket key duration & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/with-duration duration)
                    (s3/->PutObjectPresignRequest))]
    (s3/call-presigner presigner presignPutObject request)))


;; presignGetPart
;; presignCreateMultipartUpload
;; presignUploadPart
;; presignCompleteMultipartUpload
;; presignAbortMultipartUpload
