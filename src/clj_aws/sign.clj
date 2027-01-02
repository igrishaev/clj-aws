(ns clj-aws.sign
  "
  Functions to presign URLs for S3. These functions
  are pure meaning no IO is done during presigning
  calls, only calculations and hashing. Each signing
  function accepts a presigner object which gets
  created first, or allocated dynamically using the
  `with-presigner` macro. The presigner might be
  created out from a sync S3 client by passing the
  `:s3Client` key.
  "
  (:require
   [clj-aws.impl.s3 :as s3]
   [clj-aws.impl.util :as util :refer [error!]]
   [clj-aws.impl.proto :as proto])
  (:import
   (software.amazon.awssdk.services.s3 S3Client)
   (software.amazon.awssdk.services.s3.presigner S3Presigner)))

(defn presigner
  "
  Create a presigner object. Must be closed afterwards.
  Specify your own credentials, region, or endpoint (for a
  custom S3-compatible storage). The `pathStyleAccessEnabled`
  option supports https://host.com/bucket/file URls instead
  of https://bucket.host.com/file ones which sometimes is
  required.
  "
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

(defn close
  "
  Close a presigner instance
  "
  [^S3Presigner presigner]
  (.close presigner))

(defmacro with-presigner
  "
  Temporary allocate a new presigner object out from
  the args and bind it to the `bind` symbol. The presigner
  gets closed afterwards when exiting the macro.
  "
  [[bind & args] & body]
  `(with-open [~bind (presigner ~@args)]
     ~@body))

(defn presignGetObject
  "
  Presign a URL to GET an object. There and below: the
  duration is everything which gets coerced to a Duration
  object. Integers and longs are treated as milliseconds.
  Accepts all options that the getObject request does.
  Returns a map with the `:url`, `:expiration` and other
  fields as well.

  Options:

  - checksumTypeAsString
  - contentDisposition
  - contentEncoding
  - contentLanguage
  - contentLength
  - contentRange
  - contentType
  - deleteMarker
  - eTag
  - expiration
  - expiresString
  - lastModified
  - versionId

  "
  [presigner bucket key duration & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/with-duration duration)
                    (s3/->GetObjectPresignRequest))]
    (s3/call-presigner presigner presignGetObject request)))

(defn presignHeadObject
  "
  Presign a URL to HEAD an object. The duration is either
  millis or Duration. Return a map with the `:url` and other
  keys.

  Options:

  - ifMatch
  - ifModifiedSince
  - ifNoneMatch
  - ifUnmodifiedSince
  - partNumber
  - range
  - responseCacheControl
  - responseContentDisposition
  - responseContentEncoding
  - responseContentLanguage
  - responseContentType
  - responseExpires
  - versionId

  "
  [presigner bucket key duration & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/with-duration duration)
                    (s3/->HeadObjectPresignRequest))]
    (s3/call-presigner presigner presignHeadObject request)))

(defn presignDeleteObject
  "
  Presign a URL to DELETE an object. The duration is either integer
  millis or a Duration object. Returns a Clojure map with a `:url`
  and other fields.

  Options:

  - mfa
  - versionId
  - ifMatch
  - ifMatchLastModifiedTime
  - ifMatchSize

  "
  [presigner bucket key duration & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/with-duration duration)
                    (s3/->DeleteObjectPresignRequest))]
    (s3/call-presigner presigner presignDeleteObject request)))

(defn presignHeadBucket
  "
  Presign a URL to HEAD an S3 bucket. The duration is either integer
  millis or a Duration object. Returns a Clojure map with a `:url`
  and other fields.

  Options:

  - expectedBucketOwner

  "
  [presigner bucket duration & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-duration duration)
                    (s3/->HeadBucketPresignRequest))]
    (s3/call-presigner presigner presignHeadBucket request)))

(defn presignPutObject
  "
  Presign a URL to PUT (upload) a file into S3. The client must
  perform a PUT HTTP call agains this URL passing headers and
  content matching the presigning criteria (see the options below).

  The duration is  either integer millis or a Duration object. Returns
  a Clojure  map with a `:url` and other fields. The allowed options
  match the `putObject` request.

  Options:

  - acl
  - cacheControl
  - contentDisposition
  - contentEncoding
  - contentLanguage
  - contentLength
  - contentMD5
  - contentType
  - checksumAlgorithm
  - checksumSHA1
  - checksumSHA256
  - checksumSHA512
  - checksumMD5
  - expires
  - ifMatch
  - ifNoneMatch
  - grantFullControl
  - grantRead
  - grantReadACP
  - grantWriteACP
  - writeOffsetBytes
  - metadata
  - serverSideEncryption
  - storageClass
  - tagging
  - objectLockMode

  "
  [presigner bucket key duration & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/with-duration duration)
                    (s3/->PutObjectPresignRequest))]
    (s3/call-presigner presigner presignPutObject request)))

;;
;; Need these? ping me, create an issue or contribute
;; - presignGetPart
;; - presignCreateMultipartUpload
;; - presignUploadPart
;; - presignCompleteMultipartUpload
;; - presignAbortMultipartUpload
;;

;;
;; internals
;;

(extend-protocol proto/IBorrow

  clojure.lang.IPersistentMap
  (-borrow [this]
    (presigner this))
  (-return [this]
    nil)

  S3Presigner
  (-borrow [this]
    this)
  (-return [this]
    (.close this)))
