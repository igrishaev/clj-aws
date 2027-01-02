(ns clj-aws.s3
  "
  A number of top-level functions wrapping major S3 API
  endpoints. Both `S3Client` and `S3AsyncClient` classes
  supported. Naming rules follow the official Java doc,
  e.g. `headObject`, `putObject`, `accessKey` and so one
  can find them easily.

  The client is created with either `client` or `with-client`
  forms. The API functions accept both `S3Client` and `S3AsyncClient`
  instances and branch using internal macros. The `S3AsyncClient`
  returns a `CompletableFuture` instance with its content
  coerced to `Clojure`.

  Usage:

  (s3/with-client [s3 {:accessKey ...
                       :secretKey ...
                       :sessionToken ...
                       :region ...
                       :retryStrategy :adaptive
                       :maxAttempts 16
                       :apiCallTimeout 5000
                       :apiCallAttemptTimeout 10000
                       :multipartEnabled true
                       :thresholdInBytes (* 8 1024 1024)
                       :minimumPartSizeInBytes 16
                       :apiCallBufferSizeInBytes (* 8 1024 1024)}]
    (s3/listBuckets s3))

  See the docstrings and comments below across the code.
  "
  (:require
   [clj-aws.impl.proto :as proto]
   [clj-aws.impl.s3 :as s3]
   [clj-aws.impl.util :as util :refer [error!]]
   [clj-aws.promise :as p])
  (:import
   (java.lang AutoCloseable)
   (java.io File)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3AsyncClient)))

(set! *warn-on-reflection* true)

(defn client
  "
  Build a client instance from a config map. Provides
  a number of forms for such common cases like:

  - public/secret keys + region
  - public/secret/token + region
  - a map of options for detailed control

  Supported options:

  | name                     | type             | default   | comment                                                 |
  |--------------------------+------------------+-----------+---------------------------------------------------------|
  | async?                   | bool             | false     | Whether produce an async client.                        |
  | accessKey                | string           |           | A public key to be set explicitly.                      |
  | secretKey                | string           |           | A secret key to be set explicitly.                      |
  | sessionToken             | string           |           | A session token to be set explicitlyl                   |
  | region                   | string/Region    |           | A region, gets coerced to Region.                       |
  | endpoint                 | string/URI       |           | A custom endpoint for S3-compatible services            |
  |                          |                  |           | like MinIO or Docker, e.g. http://localhost:9090        |
  | forcePathStyle           | bool             | false     | Build https://aws.amazon.com/bucket/path/to/file URLs   |
  |                          |                  |           | rather than https://bucket.aws.amazon.com/path/to/file. |
  | retryStrategy            | keyword          | :adaptive | Sets the adaptive retrying policy. Both nil and         |
  |                          |                  |           | :standard enable the standard one. Prefer adaptive      |
  |                          |                  |           | policy for apps that rely on S3 heavily.                |
  | maxAttempts              | int/long         |           | A custom number of retry attempts.                      |
  | headers                  | {String: String} |           | A map of String->String with custom headers             |
  |                          |                  |           | to be sent by an underlying HTTP client.                |
  | apiCallTimeout           | long             |           | How long to wait for the API response, in ms.           |
  | apiCallAttemptTimeout    | long             |           | How long to wait in the middle of retries, in ms.       |
  | multipartEnabled         | bool             | true      | Async only! Let putObject act like multipart upload.    |
  | thresholdInBytes         | long             | 8Mb       | If a body larger than that, upload it using multipart.  |
  | minimumPartSizeInBytes   | long             |           | A minimum size of a part, when using mp-upload.         |
  | apiCallBufferSizeInBytes | long             |           | ?                                                       |

  "
  ([accessKey secretKey region]
   (client {:accessKey accessKey
            :secretKey secretKey
            :region region}))

  ([accessKey secretKey sessionToken region]
   (client {:accessKey accessKey
            :secretKey secretKey
            :sessionToken sessionToken
            :region region}))

  ([{:keys [async?

            ;; main
            accessKey
            secretKey
            sessionToken
            region
            endpoint

            ;; misc
            forcePathStyle

            ;; config override
            retryStrategy
            maxAttempts
            headers
            apiCallTimeout
            apiCallAttemptTimeout

            ;; multipart
            multipartEnabled
            thresholdInBytes
            minimumPartSizeInBytes
            apiCallBufferSizeInBytes]

     ;; defaults
     :or {retryStrategy :adaptive
          multipartEnabled true}}]

   (let [creds
         (cond
           (and accessKey secretKey sessionToken)
           (s3/->AwsCredentials accessKey secretKey sessionToken)

           (and accessKey secretKey)
           (s3/->AwsCredentials accessKey secretKey))

         provider
         (when creds
           (s3/->AwsCredentialsProvider creds))

         client-config-params
         (util/capture retryStrategy
                       maxAttempts
                       headers
                       apiCallTimeout
                       apiCallAttemptTimeout)

         client-config
         (s3/->ClientOverrideConfiguration client-config-params)

         mp-config-params
         (util/capture thresholdInBytes
                       minimumPartSizeInBytes
                       apiCallBufferSizeInBytes)

         mp-config
         (s3/->MultipartConfiguration mp-config-params)]

     (cond-> (if async?
               (S3AsyncClient/builder)
               (S3Client/builder))

       provider
       (s3/call-builder credentialsProvider provider)

       region
       (s3/call-builder region (s3/->Region region))

       endpoint
       (s3/call-builder endpointOverride (s3/->URI endpoint))

       client-config
       (s3/call-builder overrideConfiguration client-config)

       (and (some? multipartEnabled) async?)
       (s3/call-builder-async multipartEnabled multipartEnabled)

       (and async? multipartEnabled)
       (s3/call-builder-async multipartConfiguration mp-config)

       (some? forcePathStyle)
       (s3/call-builder forcePathStyle forcePathStyle)

       :finally
       (s3/call-builder build)))))

(defn close
  "
  Close an S3 client, either sync or async one.
  "
  [^AutoCloseable client]
  (.close client))

(defmacro with-client
  "
  Make a client from `args` and bind it to the `bind`
  symbol. Close the client afterwards when completing
  the body block. Prefer this macro over manual client
  creation as closing as closing is crucial.
  "
  [[bind & args] & body]
  `(let [~bind (client ~@args)]
     (try
       ~@body
       (finally
         (close ~bind)))))

(defn headObject
  "
  Perform a HEAD request to an S3 object (metadata only).
  Both bucket and key are plain strings. Works with both
  sync and async clients. The result is a Clojure map
  derived from a `HeadObjectResponse` instance.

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
  [s3 bucket key & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->HeadObjectRequest))]
    (s3/call-client s3 headObject request)))

(defn getObjectAsBytes
  "
  Fetch an S3 objects as a byte array. The result is a Clojure
  map derived from a `GetObjectResponse` instance with an extra
  `:content` field with a byte array. Works with both sync
  and async clients.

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
  [s3 bucket key & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->GetObjectRequest))]
    (if (proto/async? s3)
      (let [transformer (s3/->AsyncResponseTransformer :toBytes)]
        (s3/call-client-async s3 getObject request transformer))
      (let [transformer (s3/->ResponseTransformer :toBytes)]
        (s3/call-client-sync s3 getObject request transformer)))))

(defn getObjectAsStream
  "
  Fetch and S3 object as a blocking InputStream. The result
  is a Clojure map derived from a `GetObjectResponse` instance
  where the `:content` field stores a stream. A number of things
  one should keep in mind when invoking this function:

  - Always close the stream or an underlying HTTP connection
    will stay unclosed:

    (with-open [^InputStream in (:content response)
      (process-the-stream in)

  - Handling a raw stream means it is you who is responsible
    for handling IO errors. The AWS SDK won't retry on IO
    exceptions any longer.

  - Although this API works with an async client, it's better
    to use it with a sync one only. The stream is blocking
    meaning that, when you `(.read ...)` from it, the entire
    async pipeline gets blocked.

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
  [s3 bucket key & [opt]]
  (let [{:keys [timeout]}
        opt

        request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->GetObjectRequest))]

    (if (proto/async? s3)
      (let [transformer
            (s3/->AsyncResponseTransformer :toBlockingInputStream)]
        (s3/call-client-async s3 getObject request transformer))
      (let [transformer
            (s3/->ResponseTransformer :toInputStream timeout)]
        (s3/call-client-sync s3 getObject request transformer)))))

(defn getObjectAsFile
  "
  Fetch an S3 file into a local file. The file might be a
  string pointing to a local file, a `File` or a `Path`
  instances. The result is a Clojure map derived from a
  `GetObjectResponse` instance with a `:content` field with
  a `File` object. Works with both sync and async clients
  with no issues.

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
  [s3 bucket key file & [opt]]
  (let [request
        (-> opt
            (s3/with-bucket bucket)
            (s3/with-key key)
            (s3/->GetObjectRequest))

        file
        (s3/->File file)

        finalize
        (util/fn-once [data]
          (assoc data :content file))]

    (if (proto/async? s3)
      (let [transformer (s3/->AsyncResponseTransformer file)]
        (-> s3
            (s3/call-client-async getObject request transformer)
            (p/then-fn finalize)))

      (with-open [out (s3/->OutputStream file)]
        (let [transformer (s3/->ResponseTransformer out)]
          (-> s3
              (s3/call-client-sync getObject request transformer)
              (finalize)))))))

(defn getObjectAsTempFile
  "
  Fetch an S3 object into a local temporary file. Acts like
  a wrapper on top of the `getObjectAsFile` function, but the
  file is prepared for you. Accepts a number of options for
  the temp file like `prefix`, `suffix`, and `deleteOnExit`.
  The result is a Clojure map derived from a `GetObjectResponse`
  instance with a `:content` field with a temp `File` object.
  Works both sync and async clients.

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
  [s3 bucket key & [{:as opt
                     :keys [prefix
                            suffix
                            deleteOnExit]
                     :or {prefix "aws_"
                          suffix ".s3"
                          deleteOnExit false}}]]
  (let [file (File/createTempFile prefix suffix)]
    (when deleteOnExit
      (.deleteOnExit file))
    (getObjectAsFile s3 bucket key file opt)))

(defn putObject
  "
  Upload content into an S3 bucket under a given key.
  The body might be an instance of:

  - String (UTF-8 by default, pass charset if needed)
  - File
  - Path
  - byte[]
  - ByteBuffer
  - InputStream (see below)

  Input streams are special. When using a sync client,
  passing `contentLength` is mandatory to upload a stream.
  Otherwise, you'll get an error.

  If you use an async client configured with a positive
  `multipartEnabled` value (which is true by default),
  passing `contentLength` is not required. In this case,
  the client will process a stream using multipart upload
  in parallel chunks. But if `multipartEnabled` was set to
  false for a client, the `contentLength` is still required.

  Return a Clojure map derived from a `PutObjectResponse`
  instance.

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
  [s3 bucket key body & [{:as opt
                          :keys [charset
                                 contentLength]}]]
  (let [request
        (-> opt
            (s3/with-bucket bucket)
            (s3/with-key key)
            (s3/->PutObjectRequest))]
    (if (proto/async? s3)
      (let [request-body
            (s3/->AsyncRequestBody body contentLength charset)]
        (s3/call-client-async s3 putObject request request-body))
      (let [request-body
            (s3/->RequestBody body contentLength charset)]
        (s3/call-client-sync s3 putObject request request-body)))))

(defn listObjects
  "
  Fetch a number of S3 objects from a bucket. Only their metadata
  is returned, not content. Works with both sync and async clients.

  Pay attention this is a legacy API; listObjectsV2 is better for
  production use.

  Listing objects returns up to 1000 files. To get more, perform
  another call passing the next marker. Objects might be
  prefixed, e.g files/reports/2025.

  Return a Clojure map derived from a ListObjectsRequest instance.
  Files are stored in a `:contents` nested vector.

  Options:

  - bucket
  - delimiter
  - encodingType
  - marker
  - int/maxKeys
  - prefix
  - expectedBucketOwner
  - requestPayer

  "
  [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->ListObjectsRequest))]
    (s3/call-client s3 listObjects request)))

(defn listObjectsV2
  "
  Fetch a number of S3 objects from a bucket. Only their metadata
  is returned, not content. Works with both sync and async client.
  Prefer this API over a legacy `listObjects` without V2 at the
  end. Listing objects returns up to 1000 entries. To get more,
  perform another call passing a `continuationToken` from a previous
  invocation. Alternatively, there are `listObjectsV2Map` and
  `listObjectsV2Paginator` functions to iterate over all objects ever.

  Returs a Clojure map derived from a `ListObjectsV2Response` instance.
  Files are stored in a `:contents` nested vector.

  Options:

  - bucket
  - delimiter
  - encodingType
  - maxKeys
  - prefix
  - continuationToken
  - fetchOwner
  - startAfter

  "
  [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->ListObjectsV2Request))]
    (s3/call-client s3 listObjectsV2 request)))

(defn listObjectsV2Paginator
  "
  Iterate through all S3 objects ever. Returns a lazy
  sequence of `listObjectsV2` calls where each next
  one uses continuation token returned by a previous
  call. The sequence gets realized one by element
  meaning that if you get the `(first ...)` item from
  it, only one call to AWS will be made.

  This API works with a sync client only! For an async
  client, consider using `listObjectsV2Map` (see below).

  The result of this function fits with the standard
  `for` macro to compose a Cartesian production of
  `listObjectsV2` and their files. To iterate over all
  files across all invocations, use this pattern:

  (for [{:keys [contents]}
        (s3/listObjectsV2Paginator s3 bucket)

        ;; add :when or :let forms if skip or calculate something

        {:as s3-object :keys [key]}
        contents]

    (process s3-object)

  Options:

  - bucket
  - delimiter
  - encodingType
  - maxKeys
  - prefix
  - continuationToken
  - fetchOwner
  - startAfter

  "
  [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->ListObjectsV2Request))]
    (if (proto/async? s3)
      (error! "listObjectsV2Paginator is available in sync mode only")
      (s3/call-client s3 listObjectsV2Paginator request))))

(defn listObjectsV2Map
  "
  A custom function with acts like `listObjectsV2Paginator` but
  but supports async clients as well. Accepts a function which
  gets called for each `listObjectsV2` response. For a sync client,
  the result is a regular `(map function (listObjectsV2Paginator)`
  form. For an async client, the function gets applied to each
  response asynchronously. The result is a future which gets completed
  when all `listObjectsV2` responses have been processed. The result
  of derefing this future is a Clojure vector of function results.

  Options:

  - bucket
  - delimiter
  - encodingType
  - maxKeys
  - prefix
  - continuationToken
  - fetchOwner
  - startAfter

  "
  [s3 bucket fn-response & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->ListObjectsV2Request))]
    (if (proto/async? s3)
      (s3/listObjectsV2Map__async s3 request fn-response)
      (let [response (s3/call-client-sync s3 listObjectsV2Paginator request)]
        (map fn-response response)))))

(defn deleteObject
  "
  Delete a given S3 object. Both sync and async clients
  are supported. The result is a Clojure map derived
  from a `DeleteObjectResponse` instance.

  Options:

  - mfa
  - versionId
  - ifMatch
  - ifMatchLastModifiedTime
  - ifMatchSize

  "
  [s3 bucket key & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/with-key key)
                    (s3/->DeleteObjectRequest))]
    (s3/call-client s3 deleteObject request)))

(defn listBuckets
  "
  List S3 buckets, up to 10000 items at one call. To get more,
  pass a continuation token from a previous invocation. Works
  with both sync and async clients. Returns a Clojure map
  derived from a `ListBucketsResponse` instance. The bucket
  items are stored in a nested `:buckets` vector.

  To iterate over all buckets ever, use either `listBucketsPaginator`
  or `listBucketsMap` functions (see below).

  Options:

  - continuationToken
  - maxBuckets
  - prefix
  - bucketRegion

  "
  [s3 & [opt]]
  (let [request (s3/->ListBucketsRequest opt)]
    (s3/call-client s3 listBuckets request)))

(defn listBucketsPaginator
  "
  Return a lazy sequence of `listBuckets` calls where each one
  relies on a previous continuation token. The sequence gets
  realized by one call only meaning that if you take the `(first)`
  item from it, only a single HTTP call to AWS will be made
  (but not 32 like most Clojure lazy collections behave).

  This API works with sync clients only! For an async client,
  conciser using `listBucketsMap` (see below).

  The paginator result fits the standard `(for)` macro. To iterate
  over all buckets across all `listBuckets` invocations, use
  this common pattern:

  (for [{:keys [buckets]}
        (s3/listBucketsPaginator s3 {...})

        {:as s3-bucket :keys [name]}
        buckets]

    (process-bucket s3-bucket)

  Options:

  - continuationToken
  - maxBuckets
  - prefix
  - bucketRegion

  "
  [s3 & [opt]]
  (let [request (s3/->ListBucketsRequest opt)]
    (if (proto/async? s3)
      (error! "listBucketsPaginator is available in sync mode only")
      (s3/call-client s3 listBucketsPaginator request))))

(defn listBucketsMap
  "
  A custom function which acts like `listBucketsPaginator` but
  works with async clients as well. Accepts a function which
  gets called for each `listBuckets` response. With a sync client,
  it works like a regular `(map fn-response (listBucketsPaginator...))`
  expression. With an async client, the function is called in the
  backgroud. The result is a future which, when completed, returns
  a vector of all `fn-response` results.

  Options:

  - continuationToken
  - maxBuckets
  - prefix
  - bucketRegion
  "

  [s3 fn-response & [opt]]
  (let [request (s3/->ListBucketsRequest opt)]
    (if (proto/async? s3)
      (s3/listBucketsMap__async s3 request fn-response)
      (let [response (s3/call-client-sync s3 listBucketsPaginator request)]
        (map fn-response response)))))

(defn headBucket [s3 bucket & [opt]]
  "
  Fetch metadata for a given S3 bucket. Works with
  both sync and async clients. Returns a Clojure map
  derived from a `HeadBucketResponse` instance.

  Options:

  - expectedBucketOwner

  "
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->HeadBucketRequest))]
    (s3/call-client s3 headBucket request)))

(defn deleteBucket
  "
  Delete a given bucket. The bucket must be empty;
  the library doesn't clean it up for you (there
  will be a helper in the future). Works with both
  sync and async clients. Returns a Clojure map
  derived from a `DeleteBucketResponse` instance.

  Options:

  - expectedBucketOwner

  "
  [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->DeleteBucketRequest))]
    (s3/call-client s3 deleteBucket request)))

(defn createBucket
  "
  Create a new bucket in S3. The bucket must not exist.
  Works with both sync and async clients. Returns a
  Clojure map derived from a `CreateBucketResponse`
  instance.

  Options:

  - acl
  - bucket
  - grantFullControl
  - grantRead
  - grantReadACP
  - grantWrite
  - grantWriteACP
  - objectLockEnabledForBucket
  - objectOwnership
  - bucketNamespace

  "
  [s3 bucket & [opt]]
  (let [request (-> opt
                    (s3/with-bucket bucket)
                    (s3/->CreateBucketRequest))]
    (s3/call-client s3 createBucket request)))
