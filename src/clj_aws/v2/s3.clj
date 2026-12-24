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

  (putObject
    [this bucket key body]
    [this bucket key body opt])

  (listObjects
    [this bucket]
    [this bucket opt])

  (listObjectsV2
    [this bucket]
    [this bucket opt])

  (listObjectsV2Paginator
    [this bucket]
    [this bucket opt])

  (deleteObject
    [this bucket key]
    [this bucket key opt])

  (listBuckets
    [this]
    [this opt])

  (listBucketsPaginator
    [this]
    [this opt])

  (headBucket
    [this bucket]
    [this bucket opt])

  (deleteBucket
    [this bucket]
    [this bucket opt])

  (createBucket
    [this bucket]
    [this bucket opt])

  (close [this]))

(load "s3/impl/api")
