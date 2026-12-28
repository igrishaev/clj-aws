(def SDK_VERSION "2.61.0")

(defproject clj-aws "0.1.0-SNAPSHOT"

  :description
  "FIXME: write description"

  :url
  "https://github.com/igrishaev/clj-aws"

  :deploy-repositories
  {"releases" {:url "https://repo.clojars.org" :creds :gpg}}

  :license
  {:name "The Unlicense"
   :url "https://choosealicense.com/licenses/unlicense/"}

  :managed-dependencies
  [[software.amazon.awssdk/s3 ~SDK_VERSION]
   [org.clojure/clojure "1.12.2"]

   ;; test
   [com.github.igrishaev/any "0.1.1"]

   ;; dev & bench
   [com.owainlewis/java-http-clj  "0.3.1-SNAPSHOT"]
   [com.github.igrishaev/virtuoso "0.1.2"]
   [com.cognitect.aws/api         "0.8.847"]
   [com.cognitect.aws/endpoints   "871.2.61.1"]
   [com.cognitect.aws/s3          "871.2.61.1"]]

  :dependencies
  [[software.amazon.awssdk/s3]
   [org.clojure/clojure :scope "provided"]]

  :profiles
  {:dev
   {:source-paths ["dev"]
    :dependencies
    [[com.owainlewis/java-http-clj]
     [com.github.igrishaev/virtuoso]
     [com.cognitect.aws/api]
     [com.cognitect.aws/endpoints]
     [com.cognitect.aws/s3]]}

   :graalvm
   {:source-paths ["graalvm"]
    :dependencies [[org.clojure/clojure]]
    :main org.project
    :target-path "target/uberjar"
    :uberjar-name "graalvm-demo.jar"}

   :uberjar
   {:aot :all
    :jvm-opts ["-Dclojure.compiler.direct-linking=true"]}

   :test
   {:dependencies
    [[com.github.igrishaev/any]]}})
