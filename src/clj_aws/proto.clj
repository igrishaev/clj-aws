(ns clj-aws.proto)

(set! *warn-on-reflection* true)

(defprotocol IClojure
  (->clj [_]))

(defprotocol IAsync
  (async? [_]))

(defprotocol IBuilder
  (credentialsProvider [this provider])
  (region [this region])
  (endpointOverride [this uri])
  (multipartEnabled [this flag])
  (multipartConfiguration [this config])
  (forcePathStyle [this flag])
  (build [this]))


(defprotocol IClient
  (listObjects
    [this bucket]
    [this bucket {:as opt :keys [a b c]}]
    "sdfsdf
sdfsdf
"
    )


  )
