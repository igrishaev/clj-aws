(ns clj-aws.proto)

(defprotocol IClojure
  (->clj [_]))

(defprotocol IAsync
  (async? [_]))

(defprotocol IClient
  (credentialsProvider [_ provider])
  (region [_ region])
  (endpointOverride [_ uri])
  (build [_]))
