(ns clj-aws.core
  (:import
   (java.net URI)
   (software.amazon.awssdk.regions Region)
   (software.amazon.awssdk.auth.credentials AwsSessionCredentials
                                            StaticCredentialsProvider)
   (software.amazon.awssdk.services.s3.paginators ListBucketsIterable)
   (software.amazon.awssdk.core ResponseBytes)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3ClientBuilder
                                       S3AsyncClient
                                       S3AsyncClientBuilder)

   (software.amazon.awssdk.services.s3.model GetObjectRequest
                                             GetObjectResponse)
   )
)


(set! *warn-on-reflection* true)


;; TODO: async client?
(defn ->client ^S3Client [{:keys [public-key
                                  secret-key
                                  token
                                  region
                                  endpoint
                                  ]}]

  (let [creds
        (AwsSessionCredentials/create public-key
                                      secret-key
                                      token)

        provider
        (when creds
          (StaticCredentialsProvider/create creds))

        j-region
        (when region
          (Region/of region))

        j-endpoint
        (when endpoint
          (URI/create endpoint))]

    (cond-> (S3Client/builder)

      provider
      ^S3ClientBuilder (.credentialsProvider provider)

      j-region
      ^S3ClientBuilder (.region j-region)

      j-endpoint
      ^S3ClientBuilder (.endpointOverride j-endpoint)

      :finally
      (.build))))


(defn get-object ^bytes [^S3Client s3 bucket key]

  (let [^GetObjectRequest request
        (-> (GetObjectRequest/builder)
            (.bucket bucket)
            (.key key))

        ^ResponseBytes response
        (.getObjectAsBytes s3 request)]

    (.asByteArray response)))


(defn list-all-buckets [^S3Client s3]
  (let [^ListBucketsIterable result
        (.listBucketsPaginator s3)]
    result))
