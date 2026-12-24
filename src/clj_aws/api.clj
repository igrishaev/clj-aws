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

  (putObject
    [this bucket key body]
    [this bucket key body opt])

  (close [this])

  )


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
