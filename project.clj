(defproject clj-aws "0.1.0-SNAPSHOT"

  :description
  "FIXME: write description"

  :url
  "https://example.com/FIXME"

  :license
  {:name "EPL-2.0 OR GPL-2.0-or-later WITH Classpath-exception-2.0"
   :url "https://www.eclipse.org/legal/epl-2.0/"}

  :dependencies
  [[org.clojure/clojure "1.12.2"]
   [software.amazon.awssdk/s3 "2.61.0"]

   [com.owainlewis/java-http-clj "0.3.1-SNAPSHOT"]
   [com.github.igrishaev/virtuoso "0.1.2"]

   [com.cognitect.aws/api       "0.8.847"]
   [com.cognitect.aws/endpoints "871.2.61.1"]
   [com.cognitect.aws/s3        "871.2.61.1"]


   ]

  :profiles
  {:uberjar
   {:aot :all
    :jvm-opts ["-Dclojure.compiler.direct-linking=true"]}

   :test
   {:dependencies
    [[com.github.igrishaev/any "0.1.1"]]}



   })
