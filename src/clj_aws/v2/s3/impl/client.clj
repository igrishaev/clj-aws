(ns clj-aws.v2.s3.impl.client
  (:require
   [clj-aws.v2.s3.impl.util :as util :refer [error!]]
   [clj-aws.v2.s3.impl.proto :as proto]
   [clj-aws.v2.s3.impl.cls :as cls])
  (:import
   (java.net URI)
   (software.amazon.awssdk.core.client.config ClientOverrideConfiguration)
   (software.amazon.awssdk.auth.credentials AwsCredentialsProvider)
   (software.amazon.awssdk.regions Region)
   (software.amazon.awssdk.services.s3.multipart MultipartConfiguration)
   (software.amazon.awssdk.services.s3 S3Client
                                       S3ClientBuilder
                                       S3AsyncClient
                                       S3AsyncClientBuilder)
   (software.amazon.awssdk.auth.credentials AwsBasicCredentials
                                            AwsSessionCredentials
                                            StaticCredentialsProvider)))

(set! *warn-on-reflection* true)

(extend-protocol proto/IAsync
  S3Client (async? [_] false)
  S3ClientBuilder (async? [_] false)
  S3AsyncClient (async? [_] true)
  S3AsyncClientBuilder (async? [_] true))

(defprotocol IClientBuilder
  (-credentialsProvider [this provider])
  (-region [this region])
  (-endpointOverride [this uri])
  (-overrideConfiguration [this config])
  (-multipartEnabled [this flag])
  (-multipartConfiguration [this config])
  (-forcePathStyle [this flag])
  (-build [this]))

#_
(util/extend-multi IClientBuilder [S3ClientBuilder S3AsyncClientBuilder]

  (-credentialsProvider
   [this ^AwsCredentialsProvider provider]
   (.credentialsProvider this provider))

  (-region
   [this region]
   (.region this region))

  (-overrideConfiguration
   [this ^ClientOverrideConfiguration config]
   (.overrideConfiguration this config))

  (-endpointOverride
   [this uri]
   (.endpointOverride this uri))

  (-forcePathStyle
   [this flag]
   (.forcePathStyle this flag))

  (-build [this] (.build this)))

(extend-protocol IClientBuilder

  S3ClientBuilder
  (-multipartEnabled
    [this flag] this)
  (-multipartConfiguration
    [this config] this)
  (-credentialsProvider
    [this ^AwsCredentialsProvider provider]
    (.credentialsProvider this provider))
  (-region
    [this region]
    (.region this region))
  (-overrideConfiguration
    [this ^ClientOverrideConfiguration config]
    (.overrideConfiguration this config))
  (-endpointOverride
    [this uri]
    (.endpointOverride this uri))
  (-forcePathStyle
    [this flag]
    (.forcePathStyle this flag))
  (-build [this] (.build this))

  S3AsyncClientBuilder
  (-multipartEnabled [this flag]
    (.multipartEnabled this flag))
  (-multipartConfiguration
    [this ^MultipartConfiguration config]
    (.multipartConfiguration this config))
  (-credentialsProvider
   [this ^AwsCredentialsProvider provider]
   (.credentialsProvider this provider))
  (-region
   [this region]
   (.region this region))
  (-overrideConfiguration
   [this ^ClientOverrideConfiguration config]
   (.overrideConfiguration this config))
  (-endpointOverride
   [this uri]
   (.endpointOverride this uri))
  (-forcePathStyle
   [this flag]
   (.forcePathStyle this flag))
  (-build [this] (.build this)))


(defn client

  ([accessKey secretKey]
   (client {:accessKey accessKey
            :secretKey secretKey}))

  ([accessKey secretKey sessionToken]
   (client {:accessKey accessKey
            :secretKey secretKey
            :sessionToken sessionToken}))

  ([{:keys [async?

            ;; main
            accessKey
            secretKey
            sessionToken
            region
            endpoint

            ;; misc
            forcePathStyle

            ;; config override
            retryStrategy
            maxAttempts
            headers
            apiCallTimeout
            apiCallAttemptTimeout

            ;; multipart
            multipartEnabled
            thresholdInBytes
            minimumPartSizeInBytes
            apiCallBufferSizeInBytes]}]

   (let [creds
         (cond
           (and accessKey secretKey sessionToken)
           (AwsSessionCredentials/create accessKey
                                         secretKey
                                         sessionToken)
           (and accessKey secretKey)
           (AwsBasicCredentials/create accessKey
                                       secretKey))

         provider
         (when creds
           (StaticCredentialsProvider/create creds))

         conf-params
         (util/capture retryStrategy
                       maxAttempts
                       headers
                       apiCallTimeout
                       apiCallAttemptTimeout)

         ;; TODO
         ;; configuration
         ;; (cls/->ClientOverrideConfiguration conf-params)

         mp-params
         (util/capture thresholdInBytes
                       minimumPartSizeInBytes
                       apiCallBufferSizeInBytes)

         multipartConfiguration
         (cls/->MultipartConfiguration mp-params)]

     (cond-> (if async?
               (S3AsyncClient/builder)
               (S3Client/builder))

       provider
       (-credentialsProvider provider)

       region
       (-region (Region/of region))

       ;; TODO
       ;; endpoint
       ;; (-endpointOverride (URI/create endpoint))

       ;; configuration
       ;; (-overrideConfiguration configuration)

       multipartEnabled
       (-multipartEnabled multipartEnabled)

       multipartConfiguration
       (-multipartConfiguration multipartConfiguration)

       (some? forcePathStyle)
       (-forcePathStyle forcePathStyle)

       :finally
       (-build)))))
