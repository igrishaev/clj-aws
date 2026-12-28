(ns org.project
  (:gen-class)
  (:require
   [clj-aws.s3 :as s3]
   [clj-aws.sign :as sign]))

(def config
  {:accessKey "aaa"
   :secretKey "bbb"
   :sessionToken "ccc"
   :region "us-west-1"
   :endpoint "http://localhost:9090"
   :pathStyleAccessEnabled true
   :s3Client nil})

(defn -main [& args]
  (println "args: " args)
  (let [result
        (sign/with-presigner [p config]
          (sign/presignGetObject p
                                 "some_bucket"
                                 "path/to/file.txt"
                                 100500))]
    (println result)))
