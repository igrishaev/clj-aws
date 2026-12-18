(ns clj-aws.core
  (:import
   (java.net URI)
   (software.amazon.awssdk.regions Region)
   (software.amazon.awssdk.auth.credentials AwsBasicCredentials
                                            AwsSessionCredentials
                                            StaticCredentialsProvider)
   (software.amazon.awssdk.services.s3.paginators ListBucketsIterable)
   (software.amazon.awssdk.core ResponseBytes
                                ResponseInputStream)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3ClientBuilder
                                       S3AsyncClient
                                       S3AsyncClientBuilder)

   (software.amazon.awssdk.services.s3.model GetObjectRequest
                                             HeadObjectRequest
                                             Owner
                                             Bucket
                                             S3Object
                                             GetObjectResponse
                                             HeadBucketResponse
                                             HeadBucketRequest
                                             GetObjectResponse
                                             HeadObjectResponse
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

  ListBucketsIterable
  (->clj [this]
    (let [iterator (.iterator this)]
      ((fn -recur []
         (lazy-seq
          (when (.hasNext iterator)
            (cons (.next iterator) (-recur))))))))

  HeadObjectResponse
  (->clj [this]
    (->map this
      cacheControl
      checksumTypeAsString
      contentDisposition
      contentLanguage
      contentLength
      contentRange
      contentType
      deleteMarker
      eTag
      expiration
      expiresString
      lastModified
      versionId))

  GetObjectResponse
  (->clj [this]
    (->map this
      checksumTypeAsString
      contentDisposition
      contentEncoding
      contentLanguage
      contentLength
      contentRange
      contentType
      deleteMarker
      eTag
      expiration
      expiresString
      lastModified
      versionId))

  ResponseInputStream
  (->clj [this]
    (-> this .response ->clj
        (assoc :inputStream this)))

  ResponseBytes
  (->clj [this]
    (.asByteArray this))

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

  java.util.List
  (->clj [this]
    (mapv ->clj this)
    #_
    {:prefix (-> this .prefix)
     :owner (-> this .owner ->clj)
     :buckets (mapv ->clj (.buckets this))})

  ListBucketsResponse
  (->clj [this]
    (->map this
      prefix
      ^:clj owner
      buckets)

    #_
    {:prefix (-> this .prefix)
     :owner (-> this .owner ->clj)
     :buckets (mapv ->clj (.buckets this))}))


;; TODO: async client?
(defn ->client ^S3Client [{:keys [accessKey
                                  secretKey
                                  sessionToken
                                  region
                                  endpoint
                                  ]}]

  (let [
        ;; creds
        ;; (AwsSessionCredentials/create accessKey
        ;;                               secretKey
        ;;                               sessionToken)

        creds
        (AwsBasicCredentials/create accessKey
                                    secretKey)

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


(defn ->flatten [coll]
  (reduce into [] coll))

(defmacro ->build [cls values]
  `(cond-> (~(symbol (str cls "/builder")))
     ~@(->flatten
        (for [value values]
          [`(some? ~value) `(~(symbol (str "." value)) ~value)]))
     :finally .build))


(defn headObject [^S3Client s3 {:keys [bucket
                                       ifMatch
                                       ifModifiedSince
                                       ifNoneMatch
                                       ifUnmodifiedSince
                                       key
                                       partNumber
                                       range
                                       responseCacheControl
                                       responseContentDisposition
                                       responseContentEncoding
                                       responseContentLanguage
                                       responseContentType
                                       responseExpires
                                       versionId]}]
  (let [^HeadObjectRequest request
        (->build HeadObjectRequest
                 [bucket
                  ifMatch
                  ifModifiedSince
                  ifNoneMatch
                  ifUnmodifiedSince
                  key
                  partNumber
                  range
                  responseCacheControl
                  responseContentDisposition
                  responseContentEncoding
                  responseContentLanguage
                  responseContentType
                  responseExpires
                  versionId])]
    (-> s3 (.headObject request) ->clj)))

(defn getObject [^S3Client s3 {:keys [bucket
                                      expectedBucketOwner
                                      ifMatch
                                      ifModifiedSince
                                      ifNoneMatch
                                      ifUnmodifiedSince
                                      key
                                      partNumber
                                      range]}]

  (let [^GetObjectRequest request
        (->build GetObjectRequest
                 [bucket
                  expectedBucketOwner
                  ifMatch
                  ifModifiedSince
                  ifNoneMatch
                  ifUnmodifiedSince
                  key
                  partNumber
                  range])]
    (-> s3 (.getObject request) ->clj)))


(defn getObjectAsBytes
  ^bytes [^S3Client s3 {:as opt
                        :keys [bucket
                               expectedBucketOwner
                               ifMatch
                               ifModifiedSince
                               ifNoneMatch
                               ifUnmodifiedSince
                               key
                               partNumber
                               range]}]
  (let [^GetObjectRequest request
        (->build GetObjectRequest
                 [bucket
                  expectedBucketOwner
                  ifMatch
                  ifModifiedSince
                  ifNoneMatch
                  ifUnmodifiedSince
                  key
                  partNumber
                  range])]
    (-> s3 (.getObjectAsBytes request) ->clj)))


;;
;; Buckets
;;


(defn listBuckets
  ([^S3Client s3]
   (-> s3 .listBuckets ->clj))

  ([^S3Client s3 {:keys [continuationToken
                         maxBuckets
                         prefix
                         bucketRegion]}]
   (let [^ListBucketsRequest request
         (->build ListBucketsRequest
                  [continuationToken
                   maxBuckets
                   prefix
                   bucketRegion])]
     (-> s3 (.listBuckets request) ->clj))))



(defn listBucketsPaginator [^S3Client s3]
  (-> s3 .listBucketsPaginator ->clj))


(defn headBucket [^S3Client s3 {:keys [bucket
                                       expectedBucketOwner]}]
  (let [^HeadBucketRequest request
        (->build HeadBucketRequest
                 [bucket
                  expectedBucketOwner])]
    (-> s3 (.headBucket request) ->clj)))
