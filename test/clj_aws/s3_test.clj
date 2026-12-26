(ns clj-aws.s3-test
  (:import
   (java.io File
            InputStream)
   (java.nio ByteBuffer)
   (java.util.concurrent ExecutionException)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3AsyncClient)
   (software.amazon.awssdk.services.s3.model NoSuchKeyException
                                             NoSuchBucketException))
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

(def aCONFIG
  (assoc CONFIG :async? true))

(defn enumerate [coll]
  (map-indexed vector coll))

(deftest test-client-opt

  (let [params
        {:retryStrategy :adaptive
         :maxAttempts 16
         :headers {"foo" "bar"
                   "abc" "xyz"
                   "test" 42
                   "lol" nil}
         :apiCallTimeout 5000
         :apiCallAttemptTimeout 10000
         :multipartEnabled true
         :thresholdInBytes (* 8 1024 1024)
         :minimumPartSizeInBytes 16
         :apiCallBufferSizeInBytes (* 8 1024 1024)}]

    (testing "sync"
      (s3/with-client [s3 (merge CONFIG params)]
        (is (instance? S3Client s3))))

    (testing "async"
      (s3/with-client [s3 (merge aCONFIG params)]
        (is (instance? S3AsyncClient s3))))))

(deftest test-list-buckets-result
  (let [result {:buckets any/vector
                :continuationToken nil
                :hasBuckets true
                :owner
                {:displayName nil
                 :id "79a59df900b949e55d96a1e698fbacedfd6e09d98eacf8f8d5218e7cd47ef2be"}
                :prefix nil}]

    (testing "sync"
      (s3/with-client [s3 CONFIG]
        (is (= result (s3/listBuckets s3)))
        (is (= {:bucketArn nil
                :bucketRegion "us-east-1"
                :creationDate any/Instant
                :name any/string}
               (-> (s3/listBuckets s3)
                   :buckets
                   first)))))

    (testing "async"
      (s3/with-client [s3 aCONFIG]
        (let [response (s3/listBuckets s3)]
          (is (future? response))
          (is (= result @response)))))))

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

(deftest test-head-bucket

  (let [result
        {:accessPointAlias nil
         :bucketArn nil
         :bucketLocationName nil
         :bucketLocationType nil
         :bucketRegion "us-east-1"}]

    (testing "sync"
      (s3/with-client [s3 CONFIG]
        (is (= result (s3/headBucket s3 "bucket1")))))

    (testing "async"
      (s3/with-client [s3 aCONFIG]
        (is (= result @(s3/headBucket s3 "bucket1")))))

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
      (s3/with-client [s3 aCONFIG]
        (try
          @(s3/headBucket s3 "bucket_aaa")
          (is false)
          (catch Exception e
            (is (-> e
                    (ex-cause)
                    (ex-message)
                    (str/includes? "Service: S3, Status Code: 404")))))))))


(deftest test-create-delete-bucket

  (testing "sync"
    (let [bucket (str (gensym "bucket"))
          response {:location (format "/%s" bucket)
                    :bucketArn nil}]
      (s3/with-client [s3 CONFIG]
        (is (= response (s3/createBucket s3 bucket)))
        (is (= {} (s3/deleteBucket s3 bucket))))))

  (testing "async"
    (let [bucket (str (gensym "bucket"))
          response {:location (format "/%s" bucket)
                    :bucketArn nil}]
      (s3/with-client [s3 aCONFIG]
        (is (= response @(s3/createBucket s3 bucket)))
        (is (= {} @(s3/deleteBucket s3 bucket)))))))

(defn spam-objects [s3 bucket n]
  (dotimes [i n]
    (let [key (format "foo/bar/file_%s.bin" i)]
      (s3/putObject s3 bucket key "test"))))

(deftest test-list-objects
  (let [bucket "bucket5"]
    (testing "sync"
      (s3/with-client [s3 CONFIG]
        (spam-objects s3 bucket 10)

        (testing "default"
          (let [result (s3/listObjects s3 bucket)]
            (is (= {:nextMarker nil
                    :encodingTypeAsString nil
                    :maxKeys 1000
                    :name bucket
                    :marker nil
                    :prefix nil
                    :delimiter nil
                    :hasContents true
                    :isTruncated false}
                   (dissoc result :contents)))
            (is (= {:key "foo/bar/file_0.bin"
                    :storageClassAsString "STANDARD"
                    :eTag "\"098f6bcd4621d373cade4e832627b4f6\""
                    :size 4
                    :hasChecksumAlgorithm true
                    :checksumTypeAsString "FULL_OBJECT"
                    :lastModified any/Instant
                    :owner {:id "79a59df900b949e55d96a1e698fbacedfd6e09d98eacf8f8d5218e7cd47ef2be"
                            :displayName nil}}
                   (-> result :contents first)))))

        (testing "paginate"
          (let [result (s3/listObjects s3 bucket {:maxKeys 3})]
            (is (= {:nextMarker "foo/bar/file_2.bin"
                    :encodingTypeAsString nil
                    :maxKeys 3
                    :name bucket
                    :marker nil
                    :prefix nil
                    :delimiter nil
                    :hasContents true
                    :isTruncated true}
                   (dissoc result :contents)))
            (is (= "foo/bar/file_0.bin"
                   (-> result :contents first :key)))
            (is (= 3
                   (-> result :contents count))))

          (let [result (s3/listObjects s3 bucket {:maxKeys 2
                                                  :marker "foo/bar/file_2.bin"})]
            (is (= "foo/bar/file_3.bin"
                   (-> result :contents first :key)))
            (is (= 2
                   (-> result :contents count)))))))

    (testing "async"
      (s3/with-client [s3 aCONFIG]
        (let [result (s3/listObjects s3 bucket)]
          (is (= {:nextMarker nil
                  :encodingTypeAsString nil
                  :maxKeys 1000
                  :name bucket
                  :marker nil
                  :prefix nil
                  :delimiter nil
                  :hasContents true
                  :isTruncated false}
                 (dissoc @result :contents))))))))


(deftest test-list-objects-v2
  (let [bucket "bucket4"]
    (testing "sync"
      (let []
        (s3/with-client [s3 CONFIG]
          (spam-objects s3 bucket 10)

          (testing "default"
            (let [result (s3/listObjectsV2 s3 bucket)]
              (is (= {:continuationToken nil
                      :keyCount 10
                      :encodingTypeAsString nil
                      :maxKeys 1000
                      :hasCommonPrefixes false
                      :name bucket
                      :nextContinuationToken nil
                      :prefix nil
                      :delimiter nil
                      :startAfter nil
                      :hasContents true
                      :isTruncated false}
                     (dissoc result :contents)))
              (is (= {:checksumTypeAsString "FULL_OBJECT"
                      :eTag "\"098f6bcd4621d373cade4e832627b4f6\""
                      :hasChecksumAlgorithm true
                      :key "foo/bar/file_0.bin"
                      :lastModified any/Instant
                      :owner nil
                      :size 4
                      :storageClassAsString "STANDARD"}
                     (-> result :contents first)))))

          (testing "paginate"
            (let [result (s3/listObjectsV2 s3 bucket {:maxKeys 3})]
              (is (= {:maxKeys 3
                      :hasContents true
                      :isTruncated true
                      :nextContinuationToken "Zm9vL2Jhci9maWxlXzIuYmlu"}
                     (select-keys result [:maxKeys
                                          :hasContents
                                          :isTruncated
                                          :nextContinuationToken])))
              (is (= 3
                     (-> result :contents count))))

            (let [result (s3/listObjectsV2 s3 bucket {:maxKeys 2
                                                      :continuationToken "Zm9vL2Jhci9maWxlXzIuYmlu"})]
              (is (= "foo/bar/file_3.bin"
                     (-> result :contents first :key)))
              (is (= 2
                     (-> result :contents count))))))))

    (testing "async"
      (s3/with-client [s3 aCONFIG]
        (let [result (s3/listObjectsV2 s3 bucket)]
          (is (= {:continuationToken nil
                  :keyCount 10
                  :encodingTypeAsString nil
                  :maxKeys 1000
                  :hasCommonPrefixes false
                  :name bucket
                  :nextContinuationToken nil
                  :prefix nil
                  :delimiter nil
                  :startAfter nil
                  :hasContents true
                  :isTruncated false}
                 (dissoc @result :contents))))))))


(deftest test-list-objects-v2-paginator
  (let [bucket "bucket4"]
    (testing "sync"
      (let []
        (s3/with-client [s3 CONFIG]
          (spam-objects s3 bucket 10)

          (testing "Cartesian production"

            (let [items
                  (for [{:keys [contents]}
                        (s3/listObjectsV2Paginator s3 bucket {:maxKeys 2})

                        {:keys [key]}
                        contents]

                    {:key key})]

              (is (= #{{:key "foo/bar/file_6.bin"}
                       {:key "foo/bar/file_2.bin"}
                       {:key "foo/bar/file_4.bin"}
                       {:key "foo/bar/file_9.bin"}
                       {:key "foo/bar/file_8.bin"}
                       {:key "foo/bar/file_5.bin"}
                       {:key "foo/bar/file_3.bin"}
                       {:key "foo/bar/file_1.bin"}
                       {:key "foo/bar/file_0.bin"}
                       {:key "foo/bar/file_7.bin"}}
                     (set items))))))))

    (testing "async"
      (s3/with-client [s3 aCONFIG]
        (try
          (s3/listObjectsV2Paginator s3 bucket {:maxKeys 2})
          (is false)
          (catch RuntimeException e
            (is e)))))))


(deftest test-list-objects-v2-map
  (let [bucket "bucket4"]
    (testing "sync"
      (s3/with-client [s3 CONFIG]
        (spam-objects s3 bucket 10)
        (let [capture! (atom 0)
              result (s3/listObjectsV2Map s3
                                          bucket
                                          (fn [response]
                                            (swap! capture! inc)
                                            (-> response :contents count))
                                          {:maxKeys 2})]

          (is (= 0 @capture!))

          (is (= 2 (first result)))
          (is (= 1 @capture!))

          (is (= 2 (second result)))
          (is (= 2 @capture!))

          (is (= 2 (last result)))
          (is (= 5 @capture!)))))



    (testing "async"
      (s3/with-client [s3 aCONFIG]

        (testing "ok"
          (let [result
                (s3/listObjectsV2Map s3
                                     bucket
                                     (fn [response]
                                       (-> response :contents count))
                                     {:maxKeys 2})]

            (is (= [2 2 2 2 2] @result))))

        (testing "error"
          (let [result
                (s3/listBucketsMap s3
                                   (fn [response]
                                     (if (-> response :buckets first :name (= "bucket3"))
                                       (/ 0 0)
                                       (-> response :contents count)))
                                   {:maxBuckets 2})]
            (try
              @result
              (is false)
              (catch ExecutionException e
                (is e)))))))))


(deftest put-head-delete-object

  (let [bucket "bucket1"
        body "abcde"
        key (format "test/%s/file.bin" (gensym "file"))]

    (testing "sync"
      (s3/with-client [s3 CONFIG]

        (let [response (s3/putObject s3 bucket key body)]
          (is (= {:bucketKeyEnabled nil
                  :checksumTypeAsString nil
                  :eTag "\"ab56b4d92b40713acc5af89985d4b786\""
                  :expiration nil
                  :serverSideEncryptionAsString nil
                  :size 5
                  :versionId nil}
                 response)))

        (let [response (s3/headObject s3 bucket key)]
          (is (= {:cacheControl nil
                  :checksumTypeAsString nil
                  :contentDisposition nil
                  :contentLanguage nil
                  :contentLength 5
                  :contentRange nil
                  :contentType "text/plain;charset=UTF-8"
                  :deleteMarker nil
                  :eTag "\"ab56b4d92b40713acc5af89985d4b786\""
                  :expiration nil
                  :expiresString nil
                  :lastModified any/Instant
                  :versionId nil}
                 response)))

        (let [response (s3/deleteObject s3 bucket key)]
          (is (= {:deleteMarker false
                  :requestChargedAsString nil
                  :versionId nil}
                 response)))

        (try
          (s3/headObject s3 bucket key)
          (is false)
          (catch NoSuchKeyException e
            (is true)))))

    (testing "async"
      (s3/with-client [s3 aCONFIG]

        (let [response (s3/putObject s3 bucket key body)]
          (is (map? @response)))

        (let [response (s3/headObject s3 bucket key)]
          (is (map? @response)))

        (let [response (s3/deleteObject s3 bucket key)]
          (is (map? @response)))

        (try
          @(s3/headObject s3 bucket key)
          (is false)
          (catch ExecutionException e
            (is (instance? NoSuchKeyException (ex-cause e)))))))))


(defn gen-bodies []
  ["hello"
   (-> "hello" .getBytes)
   (-> "hello" .getBytes io/input-stream)
   (-> "hello" .getBytes ByteBuffer/wrap)
   (doto (File/createTempFile "foo" ".bar")
     (.deleteOnExit)
     (spit "hello"))
   (doto (File/createTempFile "lol" ".bar")
     (.deleteOnExit)
     (spit "hello")
     (.toPath))])


(deftest test-put-body-types

  (let [bucket "bucket5"
        data "hello"
        len (count data)]

    (testing "sync"
      (s3/with-client [s3 CONFIG]
        (doseq [body (gen-bodies)]
          (testing (format "type: %s" (type body))
            (let [key (format "test/%s/file.bin" (gensym "file"))]
              (is (map? (s3/putObject s3 bucket key body {:contentLength len})))
              (is (map? (s3/headObject s3 bucket key))))))))

    (testing "async"
      (s3/with-client [s3 (assoc aCONFIG :multipartEnabled true)]
        (doseq [body (gen-bodies)]
          (testing (format "type: %s" (type body))
            (let [key (format "test/%s/file.bin" (gensym "file"))]
              (is (map? @(s3/putObject s3 bucket key body)))
              (is (map? @(s3/headObject s3 bucket key))))))))))

(deftest test-put-input-stream-cases

  (let [bucket "bucket5"]

    (testing "sync"
      (s3/with-client [s3 CONFIG]
        (testing "no content-length -> error"
          (let [body (-> "hello" .getBytes io/input-stream)
                key (format "test/%s/file.bin" (gensym "file"))]
            (try
              (s3/putObject s3 bucket key body)
              (is false)
              (catch Exception e
                (is (-> e
                        (ex-message)
                        (str/includes? "please provide contentLength")))))))

        (testing "content-length is less"
          (let [body (-> "hello" .getBytes io/input-stream)
                key (format "test/%s/file.bin" (gensym "file"))]

            (s3/putObject s3 bucket key body {:contentLength (short 2)})

            (is (= {:contentLength 2
                    :content [104 101]}
                   (-> (s3/getObjectAsBytes s3 bucket key)
                       (select-keys [:content :contentLength])
                       (update :content vec))))))

        (testing "content-length is greater"
          (let [body (-> "hello" .getBytes io/input-stream)
                key (format "test/%s/file.bin" (gensym "file"))]

            (try
              (s3/putObject s3 bucket key body {:contentLength (short 100)})
              (is false)
              (catch IllegalStateException e
                (is (-> e
                        (ex-message)
                        (str/includes? "The request content has fewer bytes")))))))))

    (testing "async"

      (testing "multipart off -> content-length required"
        (s3/with-client [s3 (assoc aCONFIG :multipartEnabled false)]

          (testing "no content-length -> error"
            (let [body (-> "hello" .getBytes io/input-stream)
                  key (format "test/%s/file.bin" (gensym "file"))]

              (try
                @(s3/putObject s3 bucket key body)
                (is false)
                (catch ExecutionException e
                  (is (-> e
                          (ex-cause)
                          (ex-message)
                          (str/includes? "Content-Length header must be specified")))))))

          (s3/with-client [s3 aCONFIG]
            (testing "content-length is less"
              (let [body (-> "hello" .getBytes io/input-stream)
                    key (format "test/%s/file.bin" (gensym "file"))]
                @(s3/putObject s3 bucket key body {:contentLength (short 2)})
                (is (= {:contentLength 2
                        :content [104 101]}
                       (-> @(s3/getObjectAsBytes s3 bucket key)
                           (select-keys [:content :contentLength])
                           (update :content vec))))))

            (testing "content-length is greater"
              (let [body (-> "hello" .getBytes io/input-stream)
                    key (format "test/%s/file.bin" (gensym "file"))]

                (try
                  @(s3/putObject s3 bucket key body {:contentLength (short 100)})
                  (is false)
                  (catch ExecutionException e
                    (is (-> e
                            (ex-cause)
                            (ex-message)
                            (str/includes? "The request content has fewer bytes")))))))))))))

(deftest test-get-object-cases

  (let [bucket "bucket5"]

    (testing "sync"
      (s3/with-client [s3 CONFIG]
        (let [body "hello"
              key (format "test/%s/file.bin" (gensym "file"))]
          (s3/putObject s3 bucket key body)

          (testing "missing"
            (try
              (s3/getObjectAsBytes s3 bucket "aaa/bbb/ccc")
              (is false)
              (catch NoSuchKeyException e
                (is true))))

          (testing "as bytes"
            (let [response (s3/getObjectAsBytes s3 bucket key)]
              (is (= {:contentType "text/plain;charset=UTF-8"
                      :content [104 101 108 108 111]}
                     (-> response
                         (update :content vec)
                         (select-keys [:contentType :content]))))))

          (testing "as stream"
            (let [response (s3/getObjectAsStream s3 bucket key)]
              (is (instance? InputStream (:content response)))
              (is (= 5 (-> response :contentLength)))
              (is (= "hello" (-> response :content slurp)))))

          (testing "as file"
            (let [file
                  (doto (File/createTempFile "xxx" ".bar")
                    (.deleteOnExit))

                  file-str
                  (str file)

                  response (s3/getObjectAsFile s3 bucket key file-str)]
              (is (map? response))
              (is (instance? File (:content response)))
              (is (= file (:content response)))
              (is (= "hello" (slurp (:content response))))))

          (testing "as temp file"
            (let [response
                  (s3/getObjectAsTempFile s3 bucket key {:deleteOnExit true
                                                         :prefix "test_"
                                                         :suffix ".xyz"})
                  ^File file (:content response)]
              (is (map? response))
              (is (instance? File file))
              (is (= "hello" (slurp file)))
              (is (str/starts-with? (.getName file) "test_"))
              (is (str/ends-with? (.getName file) ".xyz")))))))

    (testing "async"
      (s3/with-client [s3 (assoc aCONFIG :multipartEnabled false)]
        (let [body "hello"
              key (format "test/%s/file.bin" (gensym "file"))]

          @(s3/putObject s3 bucket key body)

          (testing "as bytes"
            (let [response @(s3/getObjectAsBytes s3 bucket key)]
              (is (= {:content [104 101 108 108 111]}
                     (-> response
                         (update :content vec)
                         (select-keys [:content]))))))

          (testing "as stream"
            (let [response (s3/getObjectAsStream s3 bucket key)]
              (is (instance? InputStream (:content @response)))
              (is (= 5 (-> @response :contentLength)))
              (is (= "hello" (-> @response :content slurp)))))

          (testing "as file"
            (let [file
                  (doto (File/createTempFile "xxx" ".bar")
                    (.deleteOnExit))

                  file-str
                  (str file)

                  response
                  (s3/getObjectAsFile s3 bucket key file-str)]

              (is (map? @response))
              (is (instance? File (:content @response)))
              (is (= "hello" (slurp (:content @response))))))

          (testing "as temp file"
            (let [response
                  (s3/getObjectAsTempFile s3 bucket key {:deleteOnExit true
                                                         :prefix "test_"
                                                         :suffix ".xyz"})
                  ^File file (:content @response)]
              (is (map? @response))
              (is (instance? File file))
              (is (= "hello" (slurp file)))
              (is (str/starts-with? (.getName file) "test_"))
              (is (str/ends-with? (.getName file) ".xyz")))))))))


(deftest test-list-bucket-map

  (testing "sync"

    (s3/with-client [s3 CONFIG]

      (testing "ok"
        (let [capture! (atom 0)
              result
              (s3/listBucketsMap s3
                                 (fn [response]
                                   (swap! capture! inc)
                                   (-> response :buckets count))
                                 {:maxBuckets 2})]

          (is (= 0 @capture!))

          (is (= 2 (first result)))
          (is (= 1 @capture!))

          (is (= 2 (second result)))
          (is (= 2 @capture!))

          (is (= 1 (last result)))
          (is (= 3 @capture!))))

      (testing "error"
        (let [capture! (atom 0)
              result
              (s3/listBucketsMap s3
                                 (fn [response]
                                   (when (-> response :buckets first :name (= "bucket3"))
                                     (/ 0 0))
                                   (swap! capture! inc)
                                   (-> response :buckets count))
                                 {:maxBuckets 2})]

          (is (= 0 @capture!))

          (is (= 2 (first result)))
          (is (= 1 @capture!))

          (try
            (second result)
            (is false)
            (catch ArithmeticException e
              (is e)))

          (is (= 1 @capture!))))))

  (testing "async"

    (s3/with-client [s3 aCONFIG]

      (testing "ok"
        (let [result
              (s3/listBucketsMap s3
                                 (fn [response]
                                   (-> response :buckets count))
                                 {:maxBuckets 2})]

          (is (= [2 2 1] @result))))

      (testing "error"
        (let [result
              (s3/listBucketsMap s3
                                 (fn [response]
                                   (if (-> response :buckets first :name (= "bucket3"))
                                     (/ 0 0)
                                     (-> response :buckets count)))
                                 {:maxBuckets 2})]
          (try
            @result
            (is false)
            (catch ExecutionException e
              (is e))))))))

(deftest test-list-buckets-paginator
  (testing "sync"
    (s3/with-client [s3 CONFIG]
      (testing "Cartesian production"
        (let [bucket-responses
              (s3/listBucketsPaginator s3 {:maxBuckets 2})

              buckets
              (for [{:keys [buckets]}
                    bucket-responses

                    {:keys [name]}
                    buckets]

                {:bucket name})]

          (is (= #{{:bucket "bucket1"}
                   {:bucket "bucket2"}
                   {:bucket "bucket3"}
                   {:bucket "bucket4"}
                   {:bucket "bucket5"}}
                 (set buckets)))))))

  (testing "async"
    (s3/with-client [s3 aCONFIG]
      (try
        (s3/listBucketsPaginator s3 {:maxBuckets 2})
        (is false)
        (catch RuntimeException e
          (is e))))))


;; presign url
