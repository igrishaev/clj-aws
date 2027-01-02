(ns clj-aws.impl.proto)

(defprotocol IClojure
  (->clj [this]))

(defprotocol IAsync
  (async? [this]))

(defprotocol IBorrow
  (-borrow
    [this]
    [this a1]
    [this a1 a2]
    [this a1 a2 a3])
  (-return [this]))
