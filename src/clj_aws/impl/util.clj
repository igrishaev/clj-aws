(ns clj-aws.impl.util
  (:require
   [clj-aws.impl.proto :as proto]))

(defn error!
  ([message]
   (throw (new RuntimeException ^String message)))
  ([template & args]
   (throw (new RuntimeException ^String (apply format template args)))))

(defn ->flatten [coll]
  (reduce into [] coll))

(defn unqualify [sym]
  (let [m (meta sym)]
    (with-meta (-> sym name symbol) m)))

(defmacro capture [& syms]
  `(array-map
    ~@(->flatten
       (for [sym syms]
         [(keyword sym) sym]))))

(defmacro build [cls opt fields]
  `(let [{:keys [~@(map unqualify fields)]} ~opt]
     (cond-> (~(symbol (str cls "/builder")))
       ~@(->flatten
          (for [field fields]
            (let [ns (some-> field namespace)
                  nm (some-> field name symbol)]
              [`(some? ~nm)
               `(~(symbol (str "." nm))
                 ~(case ns
                    "int" `(int ~nm)
                    "long" `(long ~nm)
                    nm))])))
       :finally .build)))

(defmacro ->map [this & methods]
  (zipmap (map (comp keyword name) methods)
          (for [method methods]
            (cond
              (-> method namespace (= "clj"))
              `(-> ~this ~(symbol (str "." (name method))) proto/->clj)
              :else
              `(-> ~this ~(symbol (str "." method)))))))

(defmacro fn-once [[& args] & body]
  `(^{:once true} fn [~@args] ~@body))

(defmacro with-borrow [[bind & args] & body]
  `(let [~bind (proto/-borrow ~@args)]
     (try
       ~@body
       (finally
         (proto/-return ~bind)))))
