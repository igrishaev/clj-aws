(ns clj-aws.s3-test
  (:import
   (software.amazon.awssdk.services.s3.model NoSuchBucketException))
  (:require
   [clj-aws.s3 :as s3]
   [any.core :as any]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]))


(set! *warn-on-reflection* true)

(def CONFIG
  {:endpoint "http://localhost:9090"})

(def ACONFIG
  (assoc CONFIG :async? true))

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
;; head bucket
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
                :bucketRegion nil}
               result)))))

  (testing "async"
    (s3/with-client [s3 ACONFIG]
      (let [result (s3/headBucket s3 "bucket1")]
        (is (= {:accessPointAlias nil
                :bucketArn nil
                :bucketLocationName nil
                :bucketLocationType nil
                :bucketRegion nil}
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
