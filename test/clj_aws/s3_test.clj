(ns clj-aws.s3-test
  (:import
   (software.amazon.awssdk.services.s3.model NoSuchBucketException))
  (:require
   [clojure.java.io :as io]
   [clj-aws.s3 :as s3]
   [any.core :as any]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]))

(set! *warn-on-reflection* true)

(def CONFIG
  {:endpoint "http://localhost:9090"
   :forcePathStyle true})

(def ACONFIG
  (assoc CONFIG :async? true))

(deftest test-client-opt ;; todo sync and async

  (s3/with-client [s3 (assoc ACONFIG
                             :maxAttempts 16
                             :retryStrategy :adaptive
                             :multipartEnabled true
                             )]
    (is s3)
    )

  )

(deftest test-list-buckets-result
  (s3/with-client [s3 CONFIG]
    (let [result (s3/listBuckets s3)]
      (is (= {:buckets
              [{:bucketArn nil
                :bucketRegion "us-east-1"
                :creationDate any/Instant
                :name "bucket1"}
               {:bucketArn nil
                :bucketRegion "us-east-1"
                :creationDate any/Instant
                :name "bucket2"}
               {:bucketArn nil
                :bucketRegion "us-east-1"
                :creationDate any/Instant
                :name "bucket3"}
               {:bucketArn nil
                :bucketRegion "us-east-1"
                :creationDate any/Instant
                :name "bucket4"}
               {:bucketArn nil
                :bucketRegion "us-east-1"
                :creationDate any/Instant
                :name "bucket5"}]
              :continuationToken nil
              :hasBuckets true
              :owner
              {:id any/string
               :displayName nil}
              :prefix nil}
             result)))))

(deftest test-list-buckets-async
  (s3/with-client [s3 ACONFIG]
    (let [result (s3/listBuckets s3)]
      (is (future? result))
      (is (map? @result)))))

(deftest test-list-buckets-iter-manually
  (s3/with-client [s3 CONFIG]
    (let [result
          (s3/listBuckets s3 {:maxBuckets 2})

          {:keys [continuationToken]}
          result]

      (is (string? continuationToken))
      (is (= 2 (-> result :buckets count)))
      (is (true? (-> result :hasBuckets)))

      (is (= #{"bucket2" "bucket1"}
             (set (map :name (-> result :buckets)))))

      (let [result2
            (s3/listBuckets s3 {:maxBuckets 3
                                :continuationToken continuationToken})]
        (is (= #{"bucket3" "bucket4" "bucket5"}
               (set (map :name (-> result2 :buckets)))))))))


#_ ;; TODO
(deftest test-list-bucket-paginate
  (testing "sync"
    (s3/with-client [s3 CONFIG]
      (let [paginator
            (s3/listBucketsPaginator s3 {:maxBuckets 3})]

        (is (instance? clojure.lang.LazySeq paginator))

        (let [[r1 r2 r3] paginator]

          (is (= #{"bucket1" "bucket2" "bucket3"}
                 (->> r1
                      (:buckets)
                      (map :name)
                      (set))))

          (is (= #{"bucket4" "bucket5"}
                 (->> r2
                      (:buckets)
                      (map :name)
                      (set))))

          (is (nil? r3))))))

  (testing "async"
    (s3/with-client [s3 ACONFIG]
      (let [paginator
            (s3/listBucketsPaginator s3 {:maxBuckets 3})]

        (Thread/sleep 2000)

        (is (= 1 @paginator))

        ))))

;; head object
;; get object bytes
;; get object stream
;; get object file
;; get object temp file
;; put object
;; list objects
;; list objects v2
;; list objects v2 paginator
;; delete object
;; list buckets
;; list buckets paginator
;; delete bucket
;; create bucket
;; presign url


(deftest test-head-bucket

  (testing "sync"
    (s3/with-client [s3 CONFIG]
      (let [result (s3/headBucket s3 "bucket1")]
        (is (= {:accessPointAlias nil
                :bucketArn nil
                :bucketLocationName nil
                :bucketLocationType nil
                :bucketRegion "us-east-1"}
               result)))))

  (testing "async"
    (s3/with-client [s3 ACONFIG]
      (let [result (s3/headBucket s3 "bucket1")]
        (is (= {:accessPointAlias nil
                :bucketArn nil
                :bucketLocationName nil
                :bucketLocationType nil
                :bucketRegion "us-east-1"}
               @result)))))

  (testing "sync missing"
    (s3/with-client [s3 CONFIG]
      (try
        (s3/headBucket s3 "bucket_aaa")
        (is false)
        (catch NoSuchBucketException e
          (is (-> e
                  (ex-message)
                  (str/includes? "Service: S3, Status Code: 404")))))))

  (testing "async missing"
    (s3/with-client [s3 ACONFIG]
      (try
        @(s3/headBucket s3 "bucket_aaa")
        (is false)
        (catch Exception e
          (is (-> e
                  (ex-cause)
                  (ex-message)
                  (str/includes? "Service: S3, Status Code: 404"))))))))

#_
(deftest test-head-object
  (testing "sync"
    (let [content (.getBytes "hello")]
      (s3/with-client [s3 CONFIG]
        (let [result (s3/headObject s3 "bucket1" "foo/file1")]
          (is (= 1 result))
          ))))
  )


(defn enumerate [coll]
  (map-indexed vector coll))

(deftest test-object-pipeline-sync

  (let [bodies ["test"
                (-> "test" .getBytes)
                ;; (-> "test" .getBytes io/input-stream)

                ;; file
                ;; path
                ;; bb
                ;; input stream
                ;; something else
                ]]

    (s3/with-client [s3 CONFIG]

      (doseq [[i body] (enumerate bodies)]
        (testing (format "put object sync %s %s" i (type body))
          (let [key (format "foo/bar/file_%s.bin" i)
                result (s3/putObject s3 "bucket1" key body)]
            (is (map? result)))))

      #_
      (let [result (s3/listObjects s3 "bucket1")]
        (is (= 1 result))
        )

      (let [result (s3/listObjectsV2 s3 "bucket1")]
        (is (= 1 result))
        )

      #_
      (let [result (s3/headObject s3 "bucket1" "foo/bar/file_0.bin")]
        (is (= 1 result))
        )

      #_
      (let [result (s3/getObjectAsBytes s3 "bucket1" "foo/bar/file_0.bin")]
        (is (= 33 result))
        )

      #_
      (let [result (s3/getObjectAsStream s3 "bucket1" "foo/bar/file_0.bin")]
        (is (= 55 result))
        )

      (let [file (format "%s.bin" (random-uuid))
            result (s3/getObjectAsFile s3 "bucket1" "foo/bar/file_0.bin" file)]
        (is (= 1 result))
        )

      #_
      (let [result (s3/deleteObject s3 "bucket1" "foo/bar/file_0.bin")]
        (is (= 1 result))
        )




      )





    )


)


(deftest test-object-pipeline-async

  (let [bodies ["test"
                (-> "test" .getBytes)
                ;; (-> "test" .getBytes io/input-stream)

                ;; file
                ;; path
                ;; bb
                ;; input stream
                ;; something else
                ]]

    (s3/with-client [s3 ACONFIG]

      (doseq [[i body] (enumerate bodies)]
        (testing (format "put object sync %s %s" i (type body))
          (let [key (format "foo/bar/file_%s.bin" i)
                result (s3/putObject s3 "bucket1" key body)]
            (is (map? @result)))))

      #_
      (let [result (s3/listObjects s3 "bucket1")]
        (is (= 1 result))
        )



      (let [result (s3/headObject s3 "bucket1" "foo/bar/file_0.bin")]
        (is (= 1 @result))
        )

      #_
      (let [result (s3/getObjectAsBytes s3 "bucket1" "foo/bar/file_0.bin")]
        (is (= 1 @result))
        )

      #_
      (let [result (s3/getObjectAsStream s3 "bucket1" "foo/bar/file_0.bin")]
        (is (= 1 @result))
        )


      (let [file (format "%s.bin" (random-uuid))
            result (s3/getObjectAsFile s3 "bucket1" "foo/bar/file_0.bin" file)]
        (is (= 1 @result))
        )

      (let [result (s3/deleteObject s3 "bucket1" "foo/bar/file_0.bin")]
        (is (= 1 @result))
        )




      )





    )

  #_
  (testing "sync bytes"
    (let [content (.getBytes "hello")]
      (s3/with-client [s3 CONFIG]
        (let [result (s3/putObject s3 "bucket1" "foo/file1" content)]
          (is (= {:bucketKeyEnabled nil
                  :checksumTypeAsString nil
                  :eTag "\"5d41402abc4b2a76b9719d911017c592\""
                  :expiration nil
                  :serverSideEncryptionAsString nil
                  :size 5
                  :versionId nil}
                 result))))))

  #_
  (testing "async"
    (let [content (.getBytes "hello")]
      (s3/with-client [s3 ACONFIG]
        (let [result (s3/putObject s3 "bucket1" "foo/file2" content)]
          (is (= {:bucketKeyEnabled nil
                  :checksumTypeAsString nil
                  :eTag "\"5d41402abc4b2a76b9719d911017c592\""
                  :expiration nil
                  :serverSideEncryptionAsString nil
                  :size 5
                  :versionId nil}
                 @result)))))))


;; test input stream content-length nil
