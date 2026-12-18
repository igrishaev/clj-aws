(ns clj-aws.util
  (:require
   [clj-aws.proto :as proto]))

(defn ->flatten [coll]
  (reduce into [] coll))

(defmacro build [cls opt fields]
  `(let [{:keys [~@fields]} ~opt]
     (cond-> (~(symbol (str cls "/builder")))
       ~@(->flatten
          (for [field fields]
            [`(some? ~field) `(~(symbol (str "." field)) ~field)]))
       :finally .build)))

(defmacro ->map [this & methods]
  (zipmap (map (comp keyword name) methods)
          (for [method methods]
            (cond
              (-> method namespace (= "clj"))
              `(-> ~this ~(symbol (str "." (name method))) proto/->clj)
              :else
              `(-> ~this ~(symbol (str "." method)))))))
