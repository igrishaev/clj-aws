(ns clj-aws.impl.proto)

(defprotocol IClojure
  (->clj [this]))

(defprotocol IAsync
  (async? [this]))
