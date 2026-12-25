(ns bench
  (:require
   [clj-aws.s3 :as s3]

   [virtuoso.v3 :as v]
   [java-http-clj.core :as http]
   )

  )


(def CONFIG
  {:endpoint "http://localhost:9090"
   :forcePathStyle true})

(def bucket "bucket33177")

(defonce payload
  (byte-array (repeat (* 512 1024) (int \A))))

(defn spam-objects [n]
  (s3/with-client [s3 CONFIG]
    (dotimes [i n]
      (let [key (format "foo/bar/file_%s.bin" i)]
        (s3/putObject s3 bucket key payload)))))

(def LIMIT 10000)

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
     (let [key (format "http://localhost:9090/%s/foo/bar/file_%s.bin" bucket i)]
       (http/get key {:as :bytes})))))

(defn test-http-clent-virt []
  (v/pmap 256
          (fn [i]
            (let [key (format "http://localhost:9090/%s/foo/bar/file_%s.bin" bucket i)]
              (http/get key {:as :bytes})))
          (range LIMIT)))

(comment

  (spam-objects LIMIT)

  ;; Elapsed time: 56156.922833 msecs
  (s3/with-client [s3 CONFIG]
    (time (count (test-s3 s3))))

  ;; Elapsed time: 37605.984334 msecs
  (s3/with-client [s3 (assoc CONFIG :async? true)]
    (time (count (map deref (test-s3-async s3)))))

  (time (count (test-http-clent)))

  ;; Elapsed time: 41019.760625 msecs
  (time (count (test-http-clent-virt)))

  )
