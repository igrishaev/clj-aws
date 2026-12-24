(ns clj-aws.impl.proto)

(defprotocol IClojure
  (->clj [_]))

(defprotocol IAsync
  (async? [_]))
