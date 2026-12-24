(ns clj-aws.impl
  (:import
   (java.util.function Function)
   (java.util.concurrent CompletableFuture)
   (software.amazon.awssdk.core.sync RequestBody
                                     ResponseTransformer)
   (software.amazon.awssdk.core.async AsyncRequestBody
                                      AsyncResponseTransformer)
   (software.amazon.awssdk.services.s3.model GetObjectRequest
                                             HeadObjectRequest)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3AsyncClient)))

(alias 'api 'clj-aws.api)

(defn ->flatten [coll]
  (reduce into [] coll))

(defmacro extend-multi [proto classes & body]
  `(extend-protocol ~proto
     ~@(->flatten
         (for [class classes]
           `[~class ~@body]))))

(defn with-bucket [opt bucket]
  (assoc opt :bucket bucket))

(defn with-key [opt key]
  (assoc opt :key key))

(defn unqualify [sym]
  (let [m (meta sym)]
    (with-meta (-> sym name symbol) m)))

(defmacro build [cls opt fields]
  `(let [{:keys [~@(map unqualify fields)]} ~opt]
     (cond-> (~(symbol (str cls "/builder")))
       ~@(->flatten
          (for [field fields]
            (let [ns (some-> field namespace)
                  nm (some-> field name symbol)]
              [`(some? ~nm)
               `(~(symbol (str "." nm))
                 ~(cond
                    (= ns "int") `(int ~nm)
                    :else nm))])))
       :finally .build)))

(defn ->HeadObjectRequest
  ^HeadObjectRequest [opt]
  (build HeadObjectRequest opt
         [bucket
          ifMatch
          ifModifiedSince
          ifNoneMatch
          ifUnmodifiedSince
          key
          partNumber
          range
          responseCacheControl
          responseContentDisposition
          responseContentEncoding
          responseContentLanguage
          responseContentType
          responseExpires
          versionId]))

(defn ->GetObjectRequest
  ^GetObjectRequest [opt]
  (build GetObjectRequest opt
         [bucket
          expectedBucketOwner
          ifMatch
          ifModifiedSince
          ifNoneMatch
          ifUnmodifiedSince
          key
          partNumber
          range]))

(defprotocol IClojure
  (->clj [_]))

(extend-multi api/IClient [S3Client S3AsyncClient]

  (headObject
   [this bucket key]
   (api/headObject this bucket key nil))

  (headObject
   [this bucket key opt]
   (let [request (-> opt
                     (with-bucket bucket)
                     (with-key key)
                     (->HeadObjectRequest))]
     (->clj (.headObject this request))))

  (getObjectAsBytes
   [this bucket key]
   (api/getObjectAsBytes this bucket key nil))

  (putObject
    [this bucket key body]
    (api/putObject this bucket key body nil)))

(extend-protocol api/IClient

  S3Client
  (getObjectAsBytes
   [this bucket key opt]
   (let [request
         (-> opt
             (with-bucket bucket)
             (with-key key)
             (->GetObjectRequest))

         transformer
         (ResponseTransformer/toBytes)]

     (->clj (.getObject this request transformer))))

  ;; TODO: call client
  (putObject
    [this bucket key body opt]
    (let [{:keys [contentLength]}
          opt

          request
          (-> opt
              (with-bucket bucket)
              (with-key key)
              #_
              (->PutObjectRequest))

          request-body nil
          #_
          (->RequestBody body contentLength)]

      (->clj (.putObject this request request-body))))


  S3AsyncClient
  (getObjectAsBytes
   [this bucket key opt]
   (let [request
         (-> opt
             (with-bucket bucket)
             (with-key key)
             (->GetObjectRequest))

         transformer
         (AsyncResponseTransformer/toBytes)]

     (->clj (.getObject this request transformer))))

  )

(extend-protocol IClojure

  nil
  (->clj [_]
    nil)

  CompletableFuture
  (->clj [this]
    (.thenApply this
                (reify Function
                  (apply [_ content]
                    (->clj content)))))



  )


#_
(extend-protocol api/IClient

  S3Client
  (headObject [this bucket key]
    (.headObject this (->HeadObjectRequest nil)))


  S3AsyncClient
  (headObject [this bucket key])

  )
