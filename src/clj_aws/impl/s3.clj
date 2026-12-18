(ns clj-aws.impl.s3
  (:require
   [clj-aws.proto :as proto]
   [clj-aws.util :as util])
  (:import
   (software.amazon.awssdk.core ResponseBytes
                                ResponseInputStream)
   (software.amazon.awssdk.services.s3.paginators ListBucketsIterable)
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
                                             ListBucketsRequest$Builder)))

(defn with-bucket [opt bucket]
  (assoc opt :bucket bucket))

(defn with-key [opt key]
  (assoc opt :key key))

(defn ->head-object-request
  ^HeadObjectRequest [opt]
  (util/build HeadObjectRequest opt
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
               versionId]))

(defn ->get-object-request
  ^GetObjectRequest [opt]
  (util/build GetObjectRequest opt
              [bucket
               expectedBucketOwner
               ifMatch
               ifModifiedSince
               ifNoneMatch
               ifUnmodifiedSince
               key
               partNumber
               range]))

(defn ->list-buckets-requet
  ^ListBucketsRequest [opt]
  (util/build ListBucketsRequest opt
              [continuationToken
               maxBuckets
               prefix
               bucketRegion]))

(defn ->head-bucket-request
  ^HeadBucketRequest [opt]
  (util/build HeadBucketRequest opt
              [bucket
               expectedBucketOwner]))

(extend-protocol proto/IClojure

  ListBucketsIterable
  (->clj [this]
    (let [iterator (.iterator this)]
      ((fn -recur []
         (lazy-seq
          (when (.hasNext iterator)
            (cons (.next iterator) (-recur))))))))

  HeadObjectResponse
  (->clj [this]
    (util/->map this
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
    (util/->map this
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
    (-> this .response proto/->clj
        (assoc :inputStream this)))

  ResponseBytes
  (->clj [this]
    (.asByteArray this))

  HeadBucketResponse
  (->clj [this]
    (util/->map this
      accessPointAlias
      bucketArn
      bucketLocationName
      bucketLocationType
      bucketRegion))

  S3Object
  (->clj [this]
    (util/->map this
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
    (util/->map this
      bucketArn
      bucketRegion
      creationDate
      name))

  Owner
  (->clj [this]
    (-> this .displayName))

  java.util.List
  (->clj [this]
    (mapv proto/->clj this))

  ListBucketsResponse
  (->clj [this]
    (util/->map this
      prefix
      clj/owner
      buckets)))
