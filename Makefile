
all: clear test test-graalvm

PWD = $(shell pwd)
NI_TAG = ghcr.io/graalvm/native-image:22.2.0
JAR = target/graalvm-demo.jar
GRAALVM_PATH = $(shell brew --prefix graalvm)
GRAALVM_FILE = graalvm_demo

NI_ARGS = \
	--initialize-at-build-time \
	--report-unsupported-elements-at-runtime \
	--no-fallback \
	-jar ${JAR} \
	-J-Dfile.encoding=UTF-8 \
	--enable-http \
	--enable-https \
	-H:+PrintClassInitialization \
	-H:+ReportExceptionStackTraces \
	-H:Log=registerResource \
	-H:Name=${GRAALVM_FILE}

.PHONY: clear
clear:
	rm -rf ${GRAALVM_FILE} ${JAR}

docker-rm:
	docker compose rm --force

docker-down:
	docker compose down --remove-orphans

docker-up: docker-down docker-rm
	docker compose up

repl:
	lein with-profile +test,+dev repl

.PHONY: test
test:
	lein test

${JAR}:
	lein with-profile +graalvm uberjar

${GRAALVM_FILE}: ${JAR}
	${GRAALVM_PATH}/bin/native-image ${NI_ARGS}

test-graalvm: ${GRAALVM_FILE}
	./${GRAALVM_FILE}
