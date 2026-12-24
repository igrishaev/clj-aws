(ns clj-aws.impl.s3
  (:require
   [clj-aws.proto :as proto]
   [clj-aws.util :as util])
  (:import
   (software.amazon.awssdk.services.s3.multipart MultipartConfiguration)
   (software.amazon.awssdk.core.client.config ClientOverrideConfiguration)
   (software.amazon.awssdk.retries StandardRetryStrategy
                                   AdaptiveRetryStrategy)
   (software.amazon.awssdk.retries.api RetryStrategy
                                       RetryStrategy$Builder)
   (java.time Duration)
   (java.util List)
   (java.util.function Function)
   (java.util.concurrent CompletableFuture)
   (java.io File
            InputStream)
   (java.nio ByteBuffer)
   (java.nio.file Path)
   (software.amazon.awssdk.auth.credentials AwsCredentialsProvider
                                            )

   (software.amazon.awssdk.core.sync RequestBody)
   (software.amazon.awssdk.core.async AsyncRequestBody)
   (software.amazon.awssdk.core ResponseBytes
                                ResponseInputStream)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3ClientBuilder
                                       S3AsyncClient
                                       S3AsyncClientBuilder)
   (software.amazon.awssdk.services.s3.paginators ListBucketsIterable
                                                  ListBucketsPublisher)
   (software.amazon.awssdk.services.s3.model GetObjectRequest
                                             PutObjectResponse
                                             HeadObjectRequest
                                             PutObjectRequest
                                             Owner
                                             Bucket
                                             S3Object
                                             GetObjectResponse
                                             HeadBucketResponse
                                             HeadBucketRequest
                                             GetObjectResponse
                                             HeadObjectResponse
                                             DeleteBucketRequest
                                             DeleteObjectRequest
                                             CreateBucketRequest
                                             ListObjectsRequest
                                             ListObjectsV2Request
                                             ListObjectsResponse
                                             ListBucketsResponse
                                             ListBucketsRequest
                                             ListBucketsRequest$Builder)))

(set! *warn-on-reflection* true)

(defmacro call-builder-async [builder method & args]
  `(. ~(with-meta builder {:tag `S3AsyncClientBuilder}) ~method ~@args))

(defmacro call-builder-sync [builder method & args]
  `(. ~(with-meta builder {:tag `S3ClientBuilder}) ~method ~@args))

(defmacro call-builder [builder method & args]
  `(if (proto/async? ~builder)
     (call-builder-async ~builder ~method ~@args)
     (call-builder-sync ~builder ~method ~@args)))

(defmacro call-client-sync [client method & args]
  `(proto/->clj (. ~(with-meta client {:tag `S3Client}) ~method ~@args)))

(defmacro call-client-async [client method & args]
  `(proto/->clj (. ~(with-meta client {:tag `S3AsyncClient}) ~method ~@args)))

(defmacro call-client [client method & args]
  `(if (proto/async? ~client)
     (call-client-async ~client ~method ~@args)
     (call-client-sync ~client ~method ~@args)))

(defn with-bucket [opt bucket]
  (assoc opt :bucket bucket))

(defn with-key [opt key]
  (assoc opt :key key))

(defn ->MultipartConfiguration
  ^MultipartConfiguration [opt]
  (util/build MultipartConfiguration opt
              [thresholdInBytes
               minimumPartSizeInBytes
               apiCallBufferSizeInBytes]))

(defn ->RetryStrategy
  ^RetryStrategy [retryStrategy maxAttempts]
  (let [^RetryStrategy$Builder builder
        (case retryStrategy
          ;; TODO default error
          (nil :standard) (StandardRetryStrategy/builder)
          (:adaptive) (AdaptiveRetryStrategy/builder))]

    (cond-> builder

      maxAttempts
      (.maxAttempts maxAttempts)

      :finally
      (.build))))

(defn ->Duration ^Duration [x]
  (cond
    (instance? Duration x) x
    (int? x) (Duration/ofMillis (long x))
    ;; TODO error
    :else (throw (ex-info "aaa" {}))))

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

(defn ->ListObjectsRequest
  ^ListObjectsRequest [opt]
  (util/build ListObjectsRequest opt
              [bucket
               delimiter
               ^String encodingType
               expectedBucketOwner
               marker
               int/maxKeys
               prefix
               ^String requestPayer]))

(defn ->ListObjectsV2Request
  ^ListObjectsV2Request [opt]
  (util/build ListObjectsV2Request opt
              [bucket
               delimiter
               ^String encodingType
               int/maxKeys
               prefix
               continuationToken
               fetchOwner
               startAfter]))

(defn ->CreateBucketRequest
  ^CreateBucketRequest [opt]
  (util/build CreateBucketRequest opt
              [^String acl
               bucket
               ;; createBucketConfiguration
               grantFullControl
               grantRead
               grantReadACP
               grantWrite
               grantWriteACP
               objectLockEnabledForBucket
               ^String objectOwnership
               ^String bucketNamespace]))

(defn ->DeleteObjectRequest
  ^DeleteObjectRequest [opt]
  (util/build DeleteObjectRequest opt
              [bucket
               key
               mfa
               versionId
               ifMatch
               ifMatchLastModifiedTime
               ifMatchSize]))

(defn ->DeleteBucketRequest
  ^DeleteBucketRequest [opt]
  (util/build DeleteBucketRequest opt
              [bucket
               expectedBucketOwner]))

(defn ->HeadObjectRequest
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

(defn ->File ^File [src]
  (cond
    (instance? File src) src
    (string? src) (new File ^String src)
    (instance? Path) (.toFile ^Path src)
    ;; TODO error
    :else (throw (ex-info "aaa" {}))))

;; TODO: unify
(defn ->AsyncRequestBody
  "
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/core/async/AsyncRequestBody.html
  "
  ^AsyncRequestBody [src contentLength]
  (cond
    (string? src)
    (AsyncRequestBody/fromString src) ;; TODO charset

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

    :else ;; TODO error
    (throw (ex-info "aaa" {})))

  )

(defn ->RequestBody
  "
  https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/core/sync/RequestBody.html
  "
  ^RequestBody [src contentLength]
  (cond
    (string? src)
    (RequestBody/fromString src) ;; TODO charset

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

    :else ;; TODO error
    (throw (ex-info "aaa" {}))))

(defn ->PutObjectRequest
  ^PutObjectRequest [opt]
  (util/build PutObjectRequest opt
              [bucket
               key
               contentLength]))

(defn ->GetObjectRequest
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

(defn ->ListBucketsRequest
  ^ListBucketsRequest [opt]
  (util/build ListBucketsRequest opt
              [continuationToken
               int/maxBuckets
               prefix
               bucketRegion]))

(defn ->HeadBucketRequest
  ^HeadBucketRequest [opt]
  (util/build HeadBucketRequest opt
              [bucket
               expectedBucketOwner]))


(extend-protocol proto/IClient

  S3Client

  (listObjects [this bucket]
    (proto/listObjects this bucket nil))

  (listObjects [this bucket opt]
    (let [request (-> opt
                      (with-bucket bucket)
                      (->ListObjectsRequest))]
      (.listObjects this request)))

  S3AsyncClient

  (listObjects [this bucket]
    (proto/listObjects this bucket nil))

  (listObjects [this bucket opt]
    (let [request (-> opt
                      (with-bucket bucket)
                      (->ListObjectsRequest))]
      (.listObjects this request)))

  )

(extend-protocol proto/IBuilder

  S3ClientBuilder
  (credentialsProvider [this ^AwsCredentialsProvider provider]
    (.credentialsProvider this provider))
  (region [this region]
    (.region this region))
  (endpointOverride [this uri]
    (.endpointOverride this uri))
  (multipartEnabled [this flag]
    (throw (ex-info "aaa" {})))
  (multipartConfiguration [this config]
    (throw (ex-info "aaa" {})))
  (forcePathStyle [this flag]
    (.forcePathStyle this flag))
  (build [this]
    (.build this))

  S3AsyncClientBuilder
  (credentialsProvider [this ^AwsCredentialsProvider provider]
    (.credentialsProvider this provider))
  (region [this region]
    (.region this region))
  (endpointOverride [this uri]
    (.endpointOverride this uri))
  (multipartEnabled [this flag]
    (.multipartEnabled this flag))
  (multipartConfiguration [this ^MultipartConfiguration config]
    (.multipartConfiguration this config))
  (forcePathStyle [this flag]
    (.forcePathStyle this flag))
  (build [this]
    (.build this))


  )


(extend-protocol proto/IAsync
  S3Client (async? [_] false)
  S3ClientBuilder (async? [_] false)
  S3AsyncClient (async? [_] true)
  S3AsyncClientBuilder (async? [_] true))

(extend-protocol proto/IClojure

  nil (->clj [_] nil)

  ListBucketsIterable
  (->clj [this]
    (let [iterator (.iterator this)]
      ((fn -recur []
         (lazy-seq
          (when (.hasNext iterator)
            (cons (-> iterator .next proto/->clj)
                  (-recur))))))))

  ListBucketsPublisher ;; TODO
  (->clj [this]
    (let [a (atom [])]
      (.subscribe this
                  (fn [response]
                    (swap! a conj (proto/->clj response)))
                  #_
                  (reify org.reactivestreams.Subscriber
                    (onNext [_ item]
                      (swap! a conj item)
                      (println item))
                    (onSubscribe [_ subs]
                      (.request ^org.reactivestreams.Subscription subs 1))))

      a))

  ListObjectsResponse
  (->clj [this]
    (util/->map this
      delimiter
      encodingTypeAsString
      hasContents
      isTruncated
      marker
      maxKeys
      name
      nextMarker
      prefix
      clj/contents))

  PutObjectResponse
  (->clj [this]
    (util/->map this
      expiration
      eTag
      checksumTypeAsString
      serverSideEncryptionAsString
      versionId
      bucketKeyEnabled
      size))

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
    [(-> this .response proto/->clj) this])

  ResponseBytes
  (->clj [this]
    [(-> this .response proto/->clj) (.asByteArray this)])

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
      clj/owner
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
    (util/->map this
      id
      displayName))

  List ;; TODO move to common
  (->clj [this]
    (mapv proto/->clj this))

  CompletableFuture ;; TODO move to common
  (->clj [this]
    (.thenApply this
                (reify Function
                  (apply [_ content]
                    (proto/->clj content)))))

  ListBucketsResponse
  (->clj [this]
    (util/->map this
      clj/buckets
      continuationToken
      hasBuckets
      clj/owner
      prefix)))
