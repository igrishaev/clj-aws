(ns clj-aws.v2.s3.impl.api
  (:require
   [clj-aws.v2.s3.impl.util :as util :refer [error!]]
   [clj-aws.v2.s3.impl.proto :refer [->clj]]
   [clj-aws.v2.s3.impl.cls :as cls])
  (:import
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

  )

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

      (call this getObject request transformer))))
