(ns clj-aws.impl.s3
  "
  Internal S3 implementation. Don't call any of these
  directly, they are all subject to change.
  "
  (:require
   [clj-aws.impl.proto :as proto]
   [clj-aws.impl.util :as util :refer [error!]]
   [clj-aws.promise :as p]
   [clojure.string :as str])
  (:import
   (java.io File
            InputStream
            OutputStream)
   (java.net URI URL)
   (java.nio ByteBuffer)
   (java.nio.charset Charset
                     StandardCharsets)

   (java.nio.file Path
                  Files
                  StandardOpenOption)
   (java.time Duration)
   (java.util List Map)
   (java.util.concurrent CompletableFuture)
   (java.util.function Function)
   (software.amazon.awssdk.auth.credentials AwsCredentials
                                            AwsBasicCredentials
                                            AwsSessionCredentials
                                            StaticCredentialsProvider
                                            AwsCredentialsProvider)
   (software.amazon.awssdk.awscore.presigner PresignedRequest)
   (software.amazon.awssdk.core FileTransformerConfiguration
                                FileTransformerConfiguration$FileWriteOption
                                FileTransformerConfiguration$FailureBehavior)
   (software.amazon.awssdk.core ResponseBytes
                                ResponseInputStream)
   (software.amazon.awssdk.core.async AsyncRequestBody
                                      AsyncResponseTransformer)
   (software.amazon.awssdk.core.client.config ClientOverrideConfiguration)
   (software.amazon.awssdk.core.sync RequestBody
                                     ResponseTransformer)
   (software.amazon.awssdk.regions Region)
   (software.amazon.awssdk.retries StandardRetryStrategy
                                   AdaptiveRetryStrategy)
   (software.amazon.awssdk.retries.api RetryStrategy
                                       RetryStrategy$Builder)
   (software.amazon.awssdk.services.s3 S3Configuration)

   (software.amazon.awssdk.services.s3 S3Client
                                       S3ClientBuilder
                                       S3AsyncClient
                                       S3AsyncClientBuilder)
   (software.amazon.awssdk.services.s3.model GetObjectRequest
                                             PutObjectResponse
                                             HeadObjectRequest
                                             PutObjectRequest
                                             Owner
                                             DeleteObjectResponse
                                             Bucket
                                             S3Object
                                             GetObjectResponse
                                             HeadBucketResponse
                                             HeadBucketRequest
                                             GetObjectResponse
                                             HeadObjectResponse
                                             DeleteBucketRequest
                                             DeleteBucketResponse
                                             DeleteObjectRequest
                                             CreateBucketRequest
                                             CreateBucketResponse
                                             ListObjectsRequest
                                             ListObjectsV2Request
                                             ListObjectsV2Response
                                             ListObjectsResponse
                                             ListBucketsResponse
                                             ListBucketsRequest
                                             ListBucketsRequest$Builder)
   (software.amazon.awssdk.services.s3.multipart MultipartConfiguration)
   (software.amazon.awssdk.services.s3.paginators ListBucketsIterable
                                                  ListBucketsPublisher
                                                  ListObjectsV2Iterable
                                                  ListObjectsV2Publisher)
   (software.amazon.awssdk.services.s3.presigner S3Presigner)
   (software.amazon.awssdk.services.s3.presigner.model GetObjectPresignRequest
                                                       HeadObjectPresignRequest
                                                       PresignedGetObjectRequest
                                                       HeadObjectPresignRequest
                                                       DeleteObjectPresignRequest
                                                       HeadBucketPresignRequest
                                                       PutObjectPresignRequest)))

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
          (nil :standard) (StandardRetryStrategy/builder)
          (:adaptive) (AdaptiveRetryStrategy/builder)
          (error! "wrong retry strategy: %s" retryStrategy))]

    (cond-> builder

      maxAttempts
      (.maxAttempts maxAttempts)

      :finally
      (.build))))

(defn ->URI ^URI [x]
  (cond
    (instance? URI x) x
    (string? x) (URI/create x)
    :else (error! "wrong URI: %s" x)))

(defn ->Duration ^Duration [x]
  (cond
    (instance? Duration x) x
    (int? x) (Duration/ofMillis (long x))
    :else (error! "wrong duration: %s" (type x))))

(defn ->Headers ^Map [headers]
  ;; must be a map of String->[String]
  (reduce-kv
   (fn [acc k v]
     (if (and k v)
       (assoc acc k [(str v)])
       acc))
   {}
   headers))

(defn ->ClientOverrideConfiguration
  ^ClientOverrideConfiguration
  [{:keys [retryStrategy
           maxAttempts
           headers
           apiCallTimeout
           apiCallAttemptTimeout]}]

  (cond-> (ClientOverrideConfiguration/builder)

    headers
    (.headers (->Headers headers))

    (or retryStrategy maxAttempts)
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
               marker
               int/maxKeys
               prefix
               expectedBucketOwner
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
    :else (error! "wrong file: %s" (type src))))

(defn ->Path ^Path [x]
  (cond
    (instance? Path x) x
    (instance? File x) (.toPath ^File x)
    (string? x) (recur (new File ^String x))
    :else (error! "wrong path: %s" x)))

(let [-opts (into-array StandardOpenOption [StandardOpenOption/CREATE])]
  (defn ->OutputStream ^OutputStream [x]
    (Files/newOutputStream (->Path x) -opts)))

(defn ->Charset
  ^Charset [x]
  (cond
    (instance? Charset x) x
    (string? x) (Charset/forName x)
    :else (error! "wrong charset parameter: %s" (type x))))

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

    (instance? InputStream src) ;; might be nil
    (AsyncRequestBody/fromInputStream src (some-> contentLength long))

    :else
    (error! "wrong async body parameter: %s" (type src))))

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
    (if contentLength
      (RequestBody/fromInputStream src (long contentLength))
      (error! "for an input stream, please provide contentLength"))

    :else
    (error! "wrong body parameter: %s" (type src))))

(defn ->enum ^String [x]
  (some-> x
          (name)
          (str/upper-case)
          (str/replace \- \_)))

(defn ->FailureBehavior
  ^FileTransformerConfiguration$FailureBehavior [x]
  (case (->enum x)
    (nil "LEAVE")
    FileTransformerConfiguration$FailureBehavior/LEAVE
    ("DELETE")
    FileTransformerConfiguration$FailureBehavior/DELETE))

(defn ->FileWriteOption
  ^FileTransformerConfiguration$FileWriteOption [x]
  (case (->enum x)
    (nil "CREATE_OR_REPLACE_EXISTING")
    FileTransformerConfiguration$FileWriteOption/CREATE_OR_REPLACE_EXISTING
    ("CREATE_NEW")
    FileTransformerConfiguration$FileWriteOption/CREATE_NEW
    ("CREATE_OR_APPEND_TO_EXISTING")
    FileTransformerConfiguration$FileWriteOption/CREATE_OR_APPEND_TO_EXISTING
    ("WRITE_TO_POSITION")
    FileTransformerConfiguration$FileWriteOption/WRITE_TO_POSITION))

(defn ->FileTransformerConfiguration
  ^FileTransformerConfiguration
  [{:keys [fileWriteOption
           failureBehavior
           executorService
           position]}]

  (cond-> (FileTransformerConfiguration/builder)

    :always
    (.fileWriteOption (->FileWriteOption fileWriteOption))

    :always
    (.failureBehavior (->FailureBehavior failureBehavior))

    executorService
    (.executorService executorService)

    position
    (.position (long position))

    :finally
    (.build)))

(defn ->AsyncResponseTransformer
  ^AsyncResponseTransformer [x]
  (case x
    (:toBytes)
    (AsyncResponseTransformer/toBytes)

    (:toBlockingInputStream)
    (AsyncResponseTransformer/toBlockingInputStream)

    (cond
      (instance? File x)
      (let [config (->FileTransformerConfiguration nil)]
        (AsyncResponseTransformer/toFile ^File x config))

      (instance? Path x)
      (let [config (->FileTransformerConfiguration nil)]
        (AsyncResponseTransformer/toFile ^Path x config))

      :else
      (error! "wrong AsyncResponseTransformer value: %s" x))))

(defn ->ResponseTransformer
  ^ResponseTransformer [x & [duration]]
  (case x
    (:toBytes)
    (ResponseTransformer/toBytes)

    (:toInputStream)
    (if duration
      (ResponseTransformer/toInputStream (->Duration duration))
      (ResponseTransformer/toInputStream))

    (cond
      (instance? File x)
      (ResponseTransformer/toFile ^File x)

      (instance? Path x)
      (ResponseTransformer/toFile ^Path x)

      (instance? OutputStream x)
      (ResponseTransformer/toOutputStream x)

      :else
      (error! "wrong ResponseTransformer value: %s" x))))

(defn ->PutObjectRequest
  ^PutObjectRequest [opt]
  (util/build PutObjectRequest opt
              [^String acl
               bucket
               cacheControl
               contentDisposition
               contentEncoding
               contentLanguage
               long/contentLength
               contentMD5
               contentType
               ^String checksumAlgorithm
               checksumSHA1
               checksumSHA256
               checksumSHA512
               checksumMD5
               expires
               ifMatch
               ifNoneMatch
               grantFullControl
               grantRead
               grantReadACP
               grantWriteACP
               key
               long/writeOffsetBytes
               metadata
               ^String serverSideEncryption
               ^String storageClass
               ^String tagging
               ^String objectLockMode]))

(defn ->GetObjectRequest
  ^GetObjectRequest [opt]
  (util/build GetObjectRequest opt
              [bucket
               ifMatch
               ifModifiedSince
               ifNoneMatch
               ifUnmodifiedSince
               key
               range
               responseCacheControl
               responseContentDisposition
               responseContentEncoding
               responseContentLanguage
               responseContentType
               responseExpires
               versionId
               partNumber
               expectedBucketOwner
               ^String checksumMode]))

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

(defn ->AwsCredentials
  (^AwsCredentials [accessKey secretKey]
   (AwsBasicCredentials/create accessKey secretKey))

  (^AwsCredentials [accessKey secretKey sessionToken]
   (AwsSessionCredentials/create accessKey
                                 secretKey
                                 sessionToken)))

(defn ->AwsCredentialsProvider
  ^AwsCredentialsProvider [creds]
  (StaticCredentialsProvider/create creds))

(defn ->Region
  ^Region [x]
  (cond
    (instance? Region x) x
    (string? x) (Region/of x)
    :else (error! "wrong region: %s" x)))

(defn listObjectsV2Map__async
  [^S3AsyncClient s3 ^ListObjectsV2Request request fn-response]
  (let [publisher (.listObjectsV2Paginator s3 request)
        collector (atom [])
        future-ok (.subscribe
                   ^ListObjectsV2Publisher publisher
                   (fn [response]
                     (let [result (-> response proto/->clj fn-response)]
                       (swap! collector conj result))))]
    (-> future-ok
        (p/then [_] @collector))))

(defn listBucketsMap__async
  [^S3AsyncClient s3 ^ListBucketsRequest request fn-response]
  (let [publisher (.listBucketsPaginator s3 request)
        collector (atom [])
        future-ok (.subscribe
                   ^ListBucketsPublisher publisher
                   (fn [response]
                     (let [result (-> response proto/->clj fn-response)]
                       (swap! collector conj result))))]
    (-> future-ok
        (p/then [_] @collector))))

(extend-protocol proto/IAsync
  S3Client (async? [_] false)
  S3ClientBuilder (async? [_] false)
  S3AsyncClient (async? [_] true)
  S3AsyncClientBuilder (async? [_] true))

(defn Iterable->clj [^Iterable this]
  (let [iterator (.iterator this)]
    ((fn -recur []
       (lazy-seq
        (when (.hasNext iterator)
          (cons (-> iterator .next proto/->clj)
                (-recur))))))))

(extend-protocol proto/IClojure

  nil (->clj [_] nil)

  URL
  (->clj [this] (str this))

  ListObjectsV2Iterable
  (->clj [this] (Iterable->clj this))

  ListBucketsIterable
  (->clj [this] (Iterable->clj this))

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

  ListObjectsV2Response
  (->clj [this]
    (util/->map this
      isTruncated
      hasContents
      clj/contents
      name
      prefix
      delimiter
      maxKeys
      hasCommonPrefixes
      encodingTypeAsString
      keyCount
      continuationToken
      nextContinuationToken
      startAfter))

  DeleteObjectResponse
  (->clj [this]
    (util/->map this
      deleteMarker
      versionId
      requestChargedAsString))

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
    (let [response (-> this .response proto/->clj)]
      (assoc response :content this)))

  ResponseBytes
  (->clj [this]
    (let [response (-> this .response proto/->clj)]
      (assoc response :content (.asByteArray this))))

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
      storageClassAsString))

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

  List
  (->clj [this]
    (mapv proto/->clj this))

  CompletableFuture
  (->clj [this]
    (.thenApply this
                (reify Function
                  (apply [_ content]
                    (proto/->clj content)))))

  CreateBucketResponse
  (->clj [this]
    (util/->map this
      location
      bucketArn))

  DeleteBucketResponse
  (->clj [this]
    (util/->map this))

  ListBucketsResponse
  (->clj [this]
    (util/->map this
      clj/buckets
      continuationToken
      hasBuckets
      clj/owner
      prefix)))

;; -- presiginig --

(extend-protocol proto/IClojure
  PresignedRequest
  (->clj [this]
    (util/->map this
      clj/url
      expiration
      isBrowserExecutable
      signedHeaders)))

(defn ->S3Configuration
  ^S3Configuration [opt]
  (util/build S3Configuration opt
              [dualstackEnabled
               accelerateModeEnabled
               pathStyleAccessEnabled
               chunkedEncodingEnabled
               expectContinueEnabled
               long/expectContinueThresholdInBytes
               useArnRegionEnabled
               multiRegionEnabled]))

(defn with-duration [opt duration]
  (assoc opt :signatureDuration duration))

(defmacro call-presigner [presigner method & args]
  (let [p (gensym "presigner")]
    `(util/with-borrow [~p ~presigner]
       (proto/->clj (. ~(with-meta p {:tag `S3Presigner}) ~method ~@args)))))

(defn ->GetObjectPresignRequest
  ^GetObjectPresignRequest [{:as opt
                             :keys [signatureDuration]}]

  (cond-> (GetObjectPresignRequest/builder)

    :always
    (.getObjectRequest (->GetObjectRequest opt))

    :always
    (.signatureDuration (->Duration signatureDuration))

    :finally
    (.build)))

(defn ->HeadObjectPresignRequest
  ^HeadObjectPresignRequest [{:as opt :keys [signatureDuration]}]
  (cond-> (HeadObjectPresignRequest/builder)

    :always
    (.headObjectRequest (->HeadObjectRequest opt))

    :always
    (.signatureDuration (->Duration signatureDuration))

    :finally
    (.build)))

(defn ->DeleteObjectPresignRequest
  ^DeleteObjectPresignRequest [{:as opt :keys [signatureDuration]}]

  (cond-> (DeleteObjectPresignRequest/builder)

    :always
    (.deleteObjectRequest (->DeleteObjectRequest opt))

    :always
    (.signatureDuration (->Duration signatureDuration))

    :finally
    (.build)))

(defn ->HeadBucketPresignRequest
  ^HeadBucketPresignRequest [{:as opt :keys [signatureDuration]}]

  (cond-> (HeadBucketPresignRequest/builder)

    :always
    (.headBucketRequest (->HeadBucketRequest opt))

    :always
    (.signatureDuration (->Duration signatureDuration))

    :finally
    (.build)))

(defn ->PutObjectPresignRequest
  ^PutObjectPresignRequest [{:as opt :keys [signatureDuration]}]

  (cond-> (PutObjectPresignRequest/builder)

    :always
    (.putObjectRequest (->PutObjectRequest opt))

    :always
    (.signatureDuration (->Duration signatureDuration))

    :finally
    (.build)))
