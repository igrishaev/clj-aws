(ns clj-aws.proto)

(defprotocol IClojure
  (->clj [_]))

(defprotocol IAsync
  (async? [_]))
