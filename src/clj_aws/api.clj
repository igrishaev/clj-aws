(ns clj-aws.api
  (:import
   (software.amazon.awssdk.services.s3 S3Client
                                       S3AsyncClient)))


(defprotocol IClient

  (headObject
    [this bucket key]
    [this bucket key opt])

  (getObjectAsBytes
    [this bucket key]
    [this bucket key opt])

  (getObjectAsStream
    [this bucket key]
    [this bucket key opt])

  (getObjectAsFile
    [this bucket key file]
    [this bucket key file opt])

  (getObjectAsTempFile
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


(defn client [{:as opt :keys [async?]}]
  (cond-> (if async?
            (S3AsyncClient/builder)
            (S3Client/builder))))


(defmacro with-client [[bind opt] & body]
  `(let [~bind (client ~opt)]
     (try
       ~@body
       (finally
         (close ~bind)))))

(load "impl")
