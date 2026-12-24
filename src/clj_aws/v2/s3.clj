(ns clj-aws.v2.s3
  (:require
   [clj-aws.v2.s3.impl.client :as client]))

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

  (close [this]))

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

(load "s3/impl/api")
