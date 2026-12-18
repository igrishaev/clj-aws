(ns clj-aws.core
  (:import
   (java.net URI)
   (software.amazon.awssdk.regions Region)
   (software.amazon.awssdk.auth.credentials AwsBasicCredentials
                                            AwsSessionCredentials
                                            StaticCredentialsProvider)
   (software.amazon.awssdk.services.s3.paginators ListBucketsIterable)
   (software.amazon.awssdk.core ResponseBytes)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3ClientBuilder
                                       S3AsyncClient
                                       S3AsyncClientBuilder)

   (software.amazon.awssdk.services.s3.model GetObjectRequest
                                             Owner
                                             Bucket
                                             S3Object
                                             HeadBucketResponse
                                             HeadBucketRequest
                                             GetObjectResponse
                                             ListBucketsResponse
                                             ListBucketsRequest
                                             ListBucketsRequest$Builder)
   )
)


(set! *warn-on-reflection* true)


(defprotocol IClojure
  (->clj [_]))


(defmacro ->map [this & methods]
  (zipmap (map keyword methods)
          (for [method methods]
            `(-> ~this ~(symbol (str "." method))))))

(extend-protocol IClojure

  HeadBucketResponse
  (->clj [this]
    (->map this
      accessPointAlias
      bucketArn
      bucketLocationName
      bucketLocationType
      bucketRegion))

  S3Object
  (->clj [this]
    (->map this
      checksumTypeAsString
      eTag
      hasChecksumAlgorithm
      key
      lastModified
      owner
      size
      storageClassAsString
      checksumType))

  Bucket
  (->clj [this]
    (->map this
      bucketArn
      bucketRegion
      creationDate
      name))

  Owner
  (->clj [this]
    (-> this .displayName))

  ListBucketsResponse
  (->clj [this]
    {:prefix (-> this .prefix)
     :owner (-> this .owner ->clj)
     :buckets (mapv ->clj (.buckets this))}))


;; TODO: async client?
(defn ->client ^S3Client [{:keys [public-key
                                  secret-key
                                  session-token
                                  region
                                  endpoint
                                  ]}]

  (let [
        ;; creds
        ;; (AwsSessionCredentials/create public-key
        ;;                               secret-key
        ;;                               session-token)

        creds
        (AwsBasicCredentials/create public-key secret-key)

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


(defn getObjectAsBytes ^bytes [^S3Client s3 {:keys [bucket key]}]
  (let [^GetObjectRequest request
        (-> (GetObjectRequest/builder)
            (.bucket bucket)
            (.key key))

        ^ResponseBytes response
        (.getObjectAsBytes s3 request)]

    (.asByteArray response)))


;;
;; Buckets
;;


(defn list-buckets
  ([^S3Client s3]
   (-> s3 .listBuckets ->clj))

  ([^S3Client s3 {:keys [continuation-token
                         max-buckets
                         prefix
                         bucket-region]}]

   (let [^ListBucketsRequest request
         (cond-> (ListBucketsRequest/builder)

           continuation-token
           (.continuationToken continuation-token)

           prefix
           (.prefix prefix)

           max-buckets
           (.maxBuckets max-buckets)

           bucket-region
           (.bucketRegion bucket-region)

           :finally
           (.build))]

     (-> s3 (.listBuckets request) ->clj))))



(defn list-all-buckets [^S3Client s3]
  (let [^ListBucketsIterable result
        (.listBucketsPaginator s3)]

    ;; todo one by one
    (map ->clj result)))


(defn head-bucket [^S3Client s3 {:keys [bucket
                                        expectedBucketOwner]}]

  (let [^HeadBucketRequest request
        (cond-> (HeadBucketRequest/builder)

          bucket
          (.bucket bucket)

          expectedBucketOwner
          (.expectedBucketOwner expectedBucketOwner)

          :finally
          (.build))]

    (-> s3 (.headBucket request) ->clj))

  )
