(ns clj-aws.v2.s3.impl.cls
  (:require
   [clj-aws.v2.s3.impl.util :as util :refer [error!]])

  (:import
   (java.io File)
   (java.nio.file Path)
   (java.time Duration)
   (software.amazon.awssdk.retries StandardRetryStrategy
                                   AdaptiveRetryStrategy)
   (software.amazon.awssdk.services.s3.multipart MultipartConfiguration)
   (software.amazon.awssdk.core.client.config ClientOverrideConfiguration)
   (software.amazon.awssdk.retries.api RetryStrategy
                                       RetryStrategy$Builder)
   (software.amazon.awssdk.services.s3.model GetObjectRequest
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
    :else (error! "wrong Duration parameter: %s" x)))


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
    :else (error! "wrong File parameter: %s" src)))
