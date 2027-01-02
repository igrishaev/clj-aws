(ns clj-aws.sign-test
  (:import)
  (:require
   [clj-aws.sign :as sign]
   [any.core :as any]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]))

(set! *warn-on-reflection* true)

(def CONFIG
  {:endpoint "http://localhost:9090"
   :pathStyleAccessEnabled true})

(deftest test-presigner
  (testing "check all possible options"
    (sign/with-presigner [p {:accessKey "aaa"
                             :secretKey "bbb"
                             :sessionToken "ccc"
                             :region "us-east-1"
                             :endpoint "http://localhost:9090"
                             :pathStyleAccessEnabled true
                             :s3Client nil}]
      (is p))))

(deftest test-pass-map-first-arg

  (let [p
        {:accessKey "aaa"
         :secretKey "bbb"
         :sessionToken "ccc"
         :region "us-west-1"}

        result
        (sign/presignGetObject p
                               "bucket"
                               "path/to/file.txt"
                               100500)
        {:keys [url]}
        result]

    (is (= {:url any/string
            :expiration any/Instant
            :isBrowserExecutable true
            :signedHeaders {"host" ["bucket.s3.us-west-1.amazonaws.com"]}}
           result))

    (is (str/starts-with? url
                          "https://bucket.s3.us-west-1.amazonaws.com/path/to/file.txt"))))


(deftest test-presigner-params
  (testing "get object, no endpoint"
    (sign/with-presigner [p {:accessKey "aaa"
                             :secretKey "bbb"
                             :sessionToken "ccc"
                             :region "us-west-1"}]
      (let [result
            (sign/presignGetObject p
                                   "bucket"
                                   "path/to/file.txt"
                                   100500)
            {:keys [url]}
            result]

        (is (= {:url any/string
                :expiration any/Instant
                :isBrowserExecutable true
                :signedHeaders {"host" ["bucket.s3.us-west-1.amazonaws.com"]}}
               result))

        (is (str/starts-with? url
                              "https://bucket.s3.us-west-1.amazonaws.com/path/to/file.txt")))))

  (testing "custom endpoint"
    (sign/with-presigner [p {:accessKey "aaa"
                             :secretKey "bbb"
                             :sessionToken "ccc"
                             :endpoint "http://foo.bar.com:9911"}]
      (let [result
            (sign/presignGetObject p
                                   "bucket"
                                   "path/to/file.txt"
                                   100500)
            {:keys [url]}
            result]

        (is (= {:url any/string
                :expiration any/Instant
                :isBrowserExecutable true
                :signedHeaders {"host" ["bucket.foo.bar.com:9911"]}}
               result))

        (is (str/starts-with? url
                              "http://bucket.foo.bar.com:9911/path/to/file.txt")))))

  (testing "path style"
    (sign/with-presigner [p {:accessKey "aaa"
                             :secretKey "bbb"
                             :sessionToken "ccc"
                             :pathStyleAccessEnabled true}]
      (let [result
            (sign/presignGetObject p
                                   "bucket"
                                   "path/to/file.txt"
                                   100500)
            {:keys [url]}
            result]

        (is (= {:url any/string
                :expiration any/Instant
                :isBrowserExecutable true
                :signedHeaders {"host" ["s3.amazonaws.com"]}}
               result))

        (is (str/starts-with? url
                              "https://s3.amazonaws.com/bucket/path/to/file.txt"))))))

(deftest test-presignHeadObject
  (sign/with-presigner [p "aaa" "bbb" "us-east-1"]
      (let [result
            (sign/presignHeadObject p
                                   "bucket"
                                   "path/to/file.txt"
                                   100500)
            {:keys [url]}
            result]

        (is (= {:url any/string
                :expiration any/Instant
                :isBrowserExecutable false
                :signedHeaders {"host" ["bucket.s3.amazonaws.com"]}}
               result))

        (is (str/starts-with? url
                              "https://bucket.s3.amazonaws.com/path/to/file.txt")))))

(deftest test-presignDeleteObject
  (sign/with-presigner [p "aaa" "bbb" "ccc" "us-east-1"]
    (let [result
          (sign/presignDeleteObject p
                                    "bucket"
                                    "path/to/file.txt"
                                    100500)
          {:keys [url]}
          result]

      (is (= {:url any/string
              :expiration any/Instant
              :isBrowserExecutable false
              :signedHeaders {"host" ["bucket.s3.amazonaws.com"]}}
             result))

      (is (str/starts-with? url
                            "https://bucket.s3.amazonaws.com/path/to/file.txt")))))


(deftest test-presignHeadBucket
  (sign/with-presigner [p "aaa" "bbb" "ccc" "us-east-1"]
    (let [result
          (sign/presignHeadBucket p
                                  "bucket"
                                  100500)
          {:keys [url]}
          result]

      (is (= {:url any/string
              :expiration any/Instant
              :isBrowserExecutable false
              :signedHeaders {"host" ["bucket.s3.amazonaws.com"]}}
             result))

      (is (str/starts-with? url
                            "https://bucket.s3.amazonaws.com")))))


(deftest test-presignPutObject
  (sign/with-presigner [p "aaa" "bbb" "ccc" "us-east-1"]
    (let [result
          (sign/presignPutObject p
                                 "bucket"
                                 "path/to/file.png"
                                 100500
                                 {:contentType "image/png"
                                  :contentLength 9999
                                  :contentLanguage "ru"
                                  :contentMD5 "123123123"})
          {:keys [url]}
          result]

      (is (= {:url any/string
              :expiration any/Instant
              :isBrowserExecutable false
              :signedHeaders {"content-length" ["9999"]
                              "content-md5" ["123123123"]
                              "host" ["bucket.s3.amazonaws.com"]
                              "content-type" ["image/png"]
                              "content-language" ["ru"]}}
             result))

      (is (str/starts-with? url
                            "https://bucket.s3.amazonaws.com/path/to/file.png")))))
