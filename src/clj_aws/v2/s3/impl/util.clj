(ns clj-aws.v2.s3.impl.util)

(set! *warn-on-reflection* true)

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

(defmacro build [[cls opt] & fields]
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

(defmacro extend-multi [proto classes & body]
  `(extend-protocol ~proto
     ~@(->flatten
         (for [class classes]
           `[~class ~@body]))))

(defmacro ->map [this & methods]
  (zipmap (map (comp keyword name) methods)
          (for [method methods]
            (cond
              (-> method namespace (= "clj"))
              `(-> ~this ~(symbol (str "." (name method))) proto/->clj)
              :else
              `(-> ~this ~(symbol (str "." method)))))))
