(ns clj-aws.v2.s3.impl.api
  (:require
   [clj-aws.v2.s3.impl.util :as util :refer [error!]]
   [clj-aws.v2.s3.impl.proto :refer [->clj]]
   [clj-aws.v2.s3.impl.cls :as cls])
  (:import
   (java.io File)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3AsyncClient)
   (software.amazon.awssdk.core.sync ResponseTransformer)
   (software.amazon.awssdk.core.async AsyncResponseTransformer))
  )

(alias 's3 'clj-aws.v2.s3)

(defn with-bucket [opt bucket]
  (assoc opt :bucket bucket))

(defn with-key [opt key]
  (assoc opt :key key))

(defmacro call [s3 method & args]
  `(->clj (~(symbol (str \. method)) ~s3 ~@args)))

(util/extend-multi s3/IClient [S3Client S3AsyncClient]

  (close [this] (.close this))

  (headObject
   [this bucket key]
   (api/headObject this bucket key nil))

  (headObject
   [this bucket key opt]
   (let [request (-> opt
                     (with-bucket bucket)
                     (with-key key)
                     (cls/->HeadObjectRequest))]
     (call this headObject request)))

  (getObjectAsBytes
   [this bucket key]
   (s3/getObjectAsBytes this bucket key nil))

  (getObjectAsStream
   [this bucket key]
   (s3/getObjectAsBytes this bucket key nil))

  (getObjectAsFile
   [this bucket key file]
   (s3/getObjectAsFile this bucket key file nil))

  (getObjectAsTempFile
   [this bucket key]
   (s3/getObjectAsTempFile this bucket key nil))

  (getObjectAsTempFile
   [this bucket key
    {:as opt
     :keys [prefix
            suffix
            deleteOnExit]
     :or {prefix "aws_"
          suffix ".s3"
          deleteOnExit false}}]
   (let [file (File/createTempFile prefix suffix)]
     (when deleteOnExit
       (.deleteOnExit file))
     (s3/getObjectAsFile this bucket key file opt)))

  (putObject
   [this bucket key body]
   (s3/putObject this bucket key body nil))

  (listObjects
   [this bucket]
   (s3/listObjects this bucket nil))

  (listObjects
   [this bucket opt]
   (let [request (-> opt
                     (with-bucket bucket)
                     (cls/->ListObjectsRequest))]
     (call this listObjects request)))

  (listObjectsV2
    [this bucket]
    (s3/listObjectsV2 this bucket nil))

  (listObjectsV2
   [this bucket opt]
   (let [request (-> opt
                     (with-bucket bucket)
                     (cls/->ListObjectsV2Request))]
     (call this listObjectsV2 request)))

  (deleteObject
   [this bucket key]
   (s3/deleteObject this bucket key nil))

  (deleteObject
   [this bucket key opt]
   (let [request (-> opt
                     (with-bucket bucket)
                     (with-key key)
                     (cls/->DeleteObjectRequest))]
     (call this deleteObject request)))

  (listBuckets
    [this] (s3/listBuckets this nil))

   (listBuckets
    [this opt]
    (let [request (cls/->ListBucketsRequest opt)]
      (call this listBuckets request)))

   (headBucket
    [this bucket] (s3/headBucket this bucket nil))

   (headBucket
    [this bucket opt]
    (let [request (-> opt
                      (with-bucket bucket)
                      (cls/->HeadBucketRequest))]
      (call this headBucket request)))

   (deleteBucket
    [this bucket] (s3/deleteBucket this bucket nil))

   (deleteBucket
    [this bucket opt]
    (let [request (-> opt
                      (with-bucket bucket)
                      (with-key key)
                      (cls/->DeleteBucketRequest))]
      (call this deleteBucket request)))

   (createBucket
    [this bucket] (s3/createBucket this bucket nil))

   (createBucket
    [this bucket opt]
    (let [request (-> opt
                      (with-bucket bucket)
                      (cls/->CreateBucketRequest))]
      (call this createBucket request))))

(extend-protocol s3/IClient

  S3Client

  (getObjectAsBytes
    [this bucket key opt]

    (let [request
          (-> opt
              (with-bucket bucket)
              (with-key key)
              (cls/->GetObjectRequest))

          transformer
          (ResponseTransformer/toBytes)]

      (call this getObject request transformer)))

  (getObjectAsStream
    [this bucket key opt]
    (let [{:keys [timeout]}
          opt

          request
          (-> opt
              (with-bucket bucket)
              (with-key key)
              (cls/->GetObjectRequest))

          transformer
          (if timeout
            (ResponseTransformer/toInputStream (cls/->Duration timeout))
            (ResponseTransformer/toInputStream))]

      (call this getObject request transformer)))

  (getObjectAsFile
    [this bucket key file opt]
    (let [request
          (-> opt
              (with-bucket bucket)
              (with-key key)
              (cls/->GetObjectRequest))

          transformer
          (ResponseTransformer/toFile (cls/->File file))]

      (call this getObject request transformer)))

  (putObject
    [this bucket key body opt]
    (let [{:keys [contentLength
                  charset]}
          opt

          request
          (-> opt
              (with-bucket bucket)
              (with-key key)
              (cls/->PutObjectRequest))

          request-body
          (cls/->RequestBody body contentLength charset)]

      (call this putObject request request-body)))

  ;; -----------

  S3AsyncClient
  (getObjectAsBytes
    [this bucket key opt]
    (let [request
          (-> opt
              (with-bucket bucket)
              (with-key key)
              (cls/->GetObjectRequest))

          transformer
          (AsyncResponseTransformer/toBytes)]

      (call this getObject request transformer)))

  (getObjectAsStream
    [this bucket key opt]
    (let [request
          (-> opt
              (with-bucket bucket)
              (with-key key)
              (cls/->GetObjectRequest))

          transformer
          (AsyncResponseTransformer/toBlockingInputStream)]

      (call this getObject request transformer)))

  (getObjectAsFile
    [this bucket key file opt]
    (let [request
          (-> opt
              (with-bucket bucket)
              (with-key key)
              (cls/->GetObjectRequest))

          transformer
          (AsyncResponseTransformer/toFile (cls/->File file))]

      (call this getObject request transformer)))

  (putObject
    [this bucket key body opt]
    (let [{:keys [contentLength
                  charset]}
          opt

          request
          (-> opt
              (with-bucket bucket)
              (with-key key)
              (cls/->PutObjectRequest))

          request-body
          (cls/->AsyncRequestBody body contentLength charset)]

      (call this putObject request request-body)))

  )
