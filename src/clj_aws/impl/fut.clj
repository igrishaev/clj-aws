(ns clj-aws.impl.fut
  "
  A number of helpers to manage CompletableFuture
  objects and their pipeline.
  "
  (:refer-clojure :exclude [catch])
  (:import
   (java.util.function Function)
   (java.util.concurrent CompletableFuture)))

(set! *warn-on-reflection* true)

(defprotocol IPromise
  (then-fn [this f])
  (catch-fn [this f]))

(extend-protocol IPromise
  CompletableFuture
  (then-fn [this f]
    (.thenApplyAsync this
                     (reify Function
                       (apply [_ x]
                         (f x)))))
  (catch-fn [this f]
    (.exceptionally this
                    (reify Function
                      (apply [_ e]
                        (f (ex-cause e)))))))

(defmacro then
  {:style/indent 1}
  [p [x] & body]
  `(then-fn ~p (^{:once true} fn [~x] ~@body)))

(defmacro catch
  {:style/indent 1}
  [p [e] & body]
  `(catch-fn ~p (^{:once true} fn [~e] ~@body)))
