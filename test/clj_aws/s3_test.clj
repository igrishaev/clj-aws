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
  (let [result {:buckets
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
                :prefix nil}]

    (testing "sync"
      (s3/with-client [s3 CONFIG]
        (is (= result (s3/listBuckets s3)))))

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

(defmacro with-bucket [[s3 bucket] & body]
  `(let [s3# ~s3 bucket# ~bucket]
     (s3/createBucket s3# bucket#)
     (try
       ~@body ;; TODO cleanup bucket
       (finally
         #_
         (s3/deleteBucket s3# bucket#)))))

(deftest test-list-objects

  (testing "sync"

    (let [bucket (str (gensym "bucket"))]
      (s3/with-client [s3 CONFIG]
        (with-bucket [s3 bucket]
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
                     (-> result :contents count)))))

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
                       (dissoc @result :contents)))))))))))


(deftest test-list-objects-v2

  (testing "sync"

    (let [bucket (str (gensym "bucket"))]
      (s3/with-client [s3 CONFIG]
        (with-bucket [s3 bucket]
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
                     (-> result :contents count)))))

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
                       (dissoc @result :contents)))))))))))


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

  (let [bucket "bucket1"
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

  (let [bucket "bucket1"]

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

  (let [bucket "bucket1"]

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


(deftest test-list-bucket-callback

  #_
  (testing "sync"

    (s3/with-client [s3 CONFIG]

      (testing "ok"
        (let [capture! (atom [])
              response (s3/listBucketsCallback s3
                                               (fn [response]
                                                 (swap! capture! conj response))
                                               {:maxBuckets 2})
              responses @capture!]

          (is (nil? response))
          (is (= 3 (count responses)))
          (is (= "bucket1"
                 (-> responses first :buckets first :name)))))

      (testing "error"
        (let [capture! (atom [])              ]

          (try
            (s3/listBucketsCallback s3
                                    (fn [response]
                                      (when (-> response :buckets first :name (= "bucket3"))
                                        (/ 0 0))
                                      (swap! capture! conj response))
                                    {:maxBuckets 2})
            (is false)
            (catch ArithmeticException e
              (is e)))

          (let [responses @capture!]
            (is (= 1 (count responses)))
            (is (= "bucket1"
                   (-> responses first :buckets first :name))))))))

  (testing "async"

    (s3/with-client [s3 aCONFIG]

      (testing "ok"
        (let [capture! (atom [])
              response (s3/listBucketsCallback s3
                                               (fn [response]
                                                 (swap! capture! conj response))
                                               {:maxBuckets 2})]

          (is (nil? response))
          (Thread/sleep 1000)

          (let [responses @capture!]
            (is (= 3 (count responses)))
            (is (= "bucket1"
                   (-> responses first :buckets first :name))))))

      ;; TODO: test try/catch
      ;; TODO: test deref future
      (testing "error"
        (let [capture! (atom [])]

          (s3/listBucketsCallback s3
                                  (fn [response]
                                    (when (-> response :buckets first :name (= "bucket3"))
                                      (/ 0 0))
                                    (swap! capture! conj response))
                                  {:maxBuckets 2})

          (Thread/sleep 1000)

          (let [responses @capture!]
            (is (= 1 (count responses)))
            (is (= "bucket1"
                   (-> responses first :buckets first :name))))))))

  )


;; list buckets paginator
;; list objects v2 paginator
;; presign url



#_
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

    (s3/with-client [s3 aCONFIG]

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
      (s3/with-client [s3 aCONFIG]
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


#_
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
    (s3/with-client [s3 aCONFIG]
      (let [paginator
            (s3/listBucketsPaginator s3 {:maxBuckets 3})]

        (Thread/sleep 2000)

        (is (= 1 @paginator))

        ))))
