(ns clj-aws.impl.fut
  "
  A number of helpers to manage CompletableFuture
  objects and their pipeline. Provide a promise-
  like functions and macros to build chain of
  actions.
  "
  (:refer-clojure :exclude [catch])
  (:import
   (java.util.function Function)
   (java.util.concurrent CompletableFuture)))

(set! *warn-on-reflection* true)

(defprotocol IPromise
  (-then [this f])
  (-then-async [this f])
  (-catch [this f]))

(extend-protocol IPromise
  CompletableFuture
  (-then [this f]
    (.thenApply this
                (reify Function
                  (apply [_ x]
                    (f x)))))

  (-then-async [this f]
    (.thenApplyAsync this
                     (reify Function
                       (apply [_ x]
                         (f x)))))
  (-catch [this f]
    (.exceptionally this
                    (reify Function
                      (apply [_ e]
                        (f (ex-cause e)))))))

(defn then-fn
  "
  Apply a function to a promise in the same thread.
  "
  [p f]
  (-then p f))

(defn then-fn-async
  "
  Apply a function to a promise in another thread.
  "
  [p f]
  (-then-async p f))

(defmacro then
  "
  A macro to perform a block of code binding a result
  to the `bind` symbol using the same thread.
  "
  {:style/indent 1}
  [p [bind] & body]
  `(-then ~p (^{:once true} fn [~bind] ~@body)))

(defmacro then-async
  "
  A macro to perform a block of code binding a result
  to the `bind` symbol using another thread.
  "
  {:style/indent 1}
  [p [bind] & body]
  `(-then-async ~p (^{:once true} fn [~bind] ~@body)))

(defmacro catch
  "
  Add an exception trap. Execute a block of code binding
  a caught exception to the `bind` symbol.
  "
  {:style/indent 1}
  [p [bind] & body]
  `(-catch ~p (^{:once true} fn [~bind] ~@body)))
