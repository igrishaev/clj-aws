(ns clj-aws.v2.s3
  (:require
   [clj-aws.v2.s3.impl.client :as client]))

(defn client
  ([accessKey secretKey]
   (client/client accessKey secretKey))

  ([accessKey secretKey sessionToken]
   (client/client accessKey secretKey sessionToken))

  ([opt]
   (client/client opt)))

(defmacro with-client [[bind & args] & body]
  `(let [~bind (client ~@args)]
     (try
       ~@body
       (finally
         (close ~bind)))))

(defprotocol IClient

  (headObject
    [this bucket key]
    [this bucket key opt]
    "
Head an S3 object. Foo bar baz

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
")

  (getObjectAsBytes ;; ok
    [this bucket key]
    [this bucket key opt])

  (getObjectAsStream ;; ok
    [this bucket key]
    [this bucket key opt])

  (getObjectAsFile ;; ok
    [this bucket key file]
    [this bucket key file opt])

  (getObjectAsTempFile ;; ok
    [this bucket key]
    [this bucket key opt])

  (putObject ;; ok
    [this bucket key body]
    [this bucket key body opt])

  (listObjects ;; ok
    [this bucket]
    [this bucket opt])

  (listObjectsV2 ;; ok
    [this bucket]
    [this bucket opt])

  (listObjectsV2Paginator
    [this bucket]
    [this bucket opt])

  (deleteObject ;; ok
    [this bucket key]
    [this bucket key opt])

  (listBuckets ;; ok
    [this]
    [this opt])

  (listBucketsPaginator
    [this]
    [this opt])

  (headBucket ;; ok
    [this bucket]
    [this bucket opt])

  (deleteBucket ;; ok
    [this bucket]
    [this bucket opt])

  (createBucket ;; ok
    [this bucket]
    [this bucket opt])

  (close [this]))

(load "s3/impl/api")
