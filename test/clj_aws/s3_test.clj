(ns clj-aws.s3-test
  (:require
   [clj-aws.s3 :as s3]
   [clojure.test :refer [deftest is]]))


(set! *warn-on-reflection* true)

(def CONFIG
  {:endpoint "http://localhost:9090"}
  )

(deftest test-list-buckets
  (s3/with-client [s3 CONFIG]
    (let [result (s3/listBuckets s3)]
      (is (= 1 result))
      )


    )
  )
