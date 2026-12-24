(ns clj-aws.v2.s3.impl.cls
  (:require
   [clj-aws.v2.s3.impl.util :as util :refer [error!]])

  (:import
   (java.nio ByteBuffer)
   (java.io File
            InputStream)
   (java.nio.file Path)
   (java.nio.charset Charset
                     StandardCharsets)
   (java.time Duration)
   (software.amazon.awssdk.core.sync RequestBody)
   (software.amazon.awssdk.core.async AsyncRequestBody)
   (software.amazon.awssdk.retries StandardRetryStrategy
                                   AdaptiveRetryStrategy)
   (software.amazon.awssdk.services.s3.multipart MultipartConfiguration)
   (software.amazon.awssdk.core.client.config ClientOverrideConfiguration)
   (software.amazon.awssdk.retries.api RetryStrategy
                                       RetryStrategy$Builder)
   (software.amazon.awssdk.services.s3.model GetObjectRequest
                                             CreateBucketRequest
                                             DeleteBucketRequest
                                             HeadBucketRequest
                                             ListBucketsRequest
                                             DeleteObjectRequest
                                             ListObjectsV2Request
                                             ListObjectsRequest
                                             PutObjectRequest
                                             HeadObjectRequest))

  )

(set! *warn-on-reflection* true)


(defn ->MultipartConfiguration
  ^MultipartConfiguration [opt]
  (util/build [MultipartConfiguration opt]
    thresholdInBytes
    minimumPartSizeInBytes
    apiCallBufferSizeInBytes))


(defn ->RetryStrategy
  ^RetryStrategy [retryStrategy maxAttempts]
  (let [^RetryStrategy$Builder builder
        (case retryStrategy
          (nil :standard) (StandardRetryStrategy/builder)
          (:adaptive) (AdaptiveRetryStrategy/builder)
          (error! "unknown retry strategy: %s" retryStrategy))]

    (cond-> builder

      maxAttempts
      (.maxAttempts maxAttempts)

      :finally
      (.build))))

(defn ->Duration ^Duration [x]
  (cond
    (instance? Duration x) x
    (int? x) (Duration/ofMillis (long x))
    :else (error! "wrong Duration parameter: %s" (type x))))


(defn ->ClientOverrideConfiguration
  ^ClientOverrideConfiguration
  [{:keys [retryStrategy
           maxAttempts
           headers
           apiCallTimeout
           apiCallAttemptTimeout]}]

  (cond-> (ClientOverrideConfiguration/builder)

    headers
    (.headers headers)

    (retryStrategy maxAttempts)
    (.retryStrategy (->RetryStrategy retryStrategy
                                     maxAttempts))

    apiCallTimeout
    (.apiCallTimeout (->Duration apiCallTimeout))

    apiCallAttemptTimeout
    (.apiCallAttemptTimeout (->Duration apiCallAttemptTimeout))

    :finally
    (.build)))

(defn ->HeadObjectRequest
  ^HeadObjectRequest [opt]
  (util/build [HeadObjectRequest opt]
    bucket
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
    versionId))

(defn ->GetObjectRequest
  ^GetObjectRequest [opt]
  (util/build [GetObjectRequest opt]
    bucket
    expectedBucketOwner
    ifMatch
    ifModifiedSince
    ifNoneMatch
    ifUnmodifiedSince
    key
    partNumber
    range))

(defn ->File ^File [src]
  (cond
    (instance? File src) src
    (string? src) (new File ^String src)
    (instance? Path) (.toFile ^Path src)
    :else (error! "wrong File parameter: %s" (type src))))

(defn ->PutObjectRequest
  ^PutObjectRequest [opt]
  (util/build [PutObjectRequest opt]
    bucket
    key
    contentLength))

(defn ->Charset
  ^Charset [x]
  (cond
    (instance? Charset x) x
    (string? x) (Charset/forName x)
    :else (error! "wrong charset parameter: %s" (type x))))

(defn ->RequestBody
  ^RequestBody [src contentLength charset]
  (cond
    (string? src)
    (if charset
      (RequestBody/fromString src (->Charset charset))
      (RequestBody/fromString src StandardCharsets/UTF_8))

    (instance? File src)
    (RequestBody/fromFile ^File src)

    (instance? Path src)
    (RequestBody/fromFile ^Path src)

    (bytes? src)
    (RequestBody/fromBytes src)

    (instance? ByteBuffer src)
    (RequestBody/fromByteBuffer src)

    (instance? InputStream src)
    (RequestBody/fromInputStream src contentLength)

    :else
    (error! "wrong body parameter: %s" (type src))))

(defn ->AsyncRequestBody
  ^AsyncRequestBody [src contentLength charset]
  (cond
    (string? src)
    (if charset
      (AsyncRequestBody/fromString src (->Charset charset))
      (AsyncRequestBody/fromString src StandardCharsets/UTF_8))

    (instance? File src)
    (AsyncRequestBody/fromFile ^File src)

    (instance? Path src)
    (AsyncRequestBody/fromFile ^Path src)

    (bytes? src)
    (AsyncRequestBody/fromBytes src)

    (instance? ByteBuffer src)
    (AsyncRequestBody/fromByteBuffer src)

    (instance? InputStream src)
    (AsyncRequestBody/fromInputStream src contentLength)

    :else
    (error! "wrong body parameter: %s" (type src))))

(defn ->ListObjectsRequest
  ^ListObjectsRequest [opt]
  (util/build [ListObjectsRequest opt]
    bucket
    delimiter
    ^String encodingType
    expectedBucketOwner
    marker
    int/maxKeys
    prefix
    ^String requestPayer))

(defn ->ListObjectsV2Request
  ^ListObjectsV2Request [opt]
  (util/build [ListObjectsV2Request opt]
    bucket
    delimiter
    ^String encodingType
    int/maxKeys
    prefix
    continuationToken
    fetchOwner
    startAfter))

(defn ->DeleteObjectRequest
  ^DeleteObjectRequest [opt]
  (util/build [DeleteObjectRequest opt]
    bucket
    key
    mfa
    versionId
    ifMatch
    ifMatchLastModifiedTime
    ifMatchSize))

(defn ->ListBucketsRequest
  ^ListBucketsRequest [opt]
  (util/build [ListBucketsRequest opt]
    continuationToken
    int/maxBuckets
    prefix
    bucketRegion))

(defn ->HeadBucketRequest
  ^HeadBucketRequest [opt]
  (util/build [HeadBucketRequest opt]
    bucket
    expectedBucketOwner))

(defn ->DeleteBucketRequest
  ^DeleteBucketRequest [opt]
  (util/build [DeleteBucketRequest opt]
    bucket
    expectedBucketOwner))

(defn ->CreateBucketRequest
  ^CreateBucketRequest [opt]
  (util/build [CreateBucketRequest opt]
    ^String acl
    bucket
    grantFullControl
    grantRead
    grantReadACP
    grantWrite
    grantWriteACP
    objectLockEnabledForBucket
    ^String objectOwnership
    ^String bucketNamespace))
