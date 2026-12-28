(ns bench
  (:import
   (java.io InputStream))
  (:require
   [clj-aws.s3 :as s3]
   [clj-aws.sign :as sign]

   [clojure.java.io :as io]
   [virtuoso.v3 :as v]
   [java-http-clj.core :as http]

   [cognitect.aws.credentials :as credentials]
   [cognitect.aws.client.api :as aws]
   )

  )


(set! *warn-on-reflection* true)


(def CONFIG
  {:accessKey "..."
   :secretKey "..."
   :region "us-west-1"
   ;; :endpoint "http://localhost:9090"
   ;; :forcePathStyle true
   })

(def bucket "kek-kak-puk")

(def payload
  (byte-array (repeat (* 512 1024) (int \A))))

(defn spam-objects [n]
  (s3/with-client [s3 CONFIG]
    (dotimes [i n]
      (let [key (format "foo/bar/file_%s.bin" i)]
        (s3/putObject s3 bucket key payload)))))

(def LIMIT 100)

(defn test-s3 [s3]
  (vec
   (for [i (range LIMIT)]
     (let [key (format "foo/bar/file_%s.bin" i)]
       (s3/getObjectAsBytes s3 bucket key)))))

(defn test-s3-async [s3]
  (for [i (range LIMIT)]
    (let [key (format "foo/bar/file_%s.bin" i)]
      (s3/getObjectAsBytes s3 bucket key))))

(defn test-http-clent []
  (vec
   (for [i (range LIMIT)]
     (let [key
           (format "https://%s.s3.us-west-1.amazonaws.com/foo/bar/file_%s.bin" bucket i)
           #_
           (format "http://localhost:9090/%s/foo/bar/file_%s.bin" bucket i)]
       (http/get key {:as :bytes})))))

(defn test-http-clent-virt []
  (v/pmap 256
          (fn [i]
            (let [key
                  (format "https://%s.s3.us-west-1.amazonaws.com/foo/bar/file_%s.bin" bucket i)
                  #_(format "http://localhost:9090/%s/foo/bar/file_%s.bin" bucket i)]
              (http/get key {:as :bytes})))
          (range LIMIT)))

(defn test-http-clent-virt-s3 [s3]
  (v/pmap 256
          (fn [i]
            (let [key (format "foo/bar/file_%s.bin" i)]
              (s3/getObjectAsBytes s3 bucket key)))
          (range LIMIT)))




(def -S3
  (aws/client
   {:api :s3
    :credentials-provider
    (credentials/basic-credentials-provider
     {:access-key-id     ""
      :secret-access-key ""})}))


(defn test-aws-s3 []
  )

(defn aws-get-object-bytes [i]
  (let [key (format "foo/bar/file_%s.bin" i)
        response (aws/invoke -S3 {:op :GetObject
                                  :request {:Bucket bucket
                                            :Key key}})]
    (when-let [^InputStream body (:Body response)]
      (with-open [in body
                  out (java.io.ByteArrayOutputStream.)]
        (io/copy in out)
        (.toByteArray out)))))


(comment

  (spam-objects LIMIT)

  ;; Elapsed time: 56156.922833 msecs | aws 85866.6925
  (s3/with-client [s3 CONFIG]
    (time (count (test-s3 s3))))

  ;; Elapsed time: 37605.984334 msecs | aws 26842.127292
  (s3/with-client [s3 (assoc CONFIG :async? true)]
    (time (count (map deref (test-s3-async s3)))))

  (time (count (test-http-clent)))

  ;; aws 182573.379125 msecs
  (time (count (test-http-clent-virt)))

  ;; Elapsed time: 41019.760625 msecs |
  (s3/with-client [s3 CONFIG]
    (time (count (test-http-clent-virt-s3 s3))))



  )

;; presigner

(comment
  (def -result
    (sign/with-presigner [p {:accessKey ""
                             :secretKey "+W"
                             :region "us-west-1"}]
      (sign/presignGetObject p
                             "foo"
                             "bar.jpg"
                             60000
                             {:responseContentDisposition "attachment"}))))
