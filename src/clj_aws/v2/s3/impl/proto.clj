(ns clj-aws.v2.s3.impl.proto)

(defprotocol IClojure
  (->clj [_]))

(defprotocol IAsync
  (async? [_]))
