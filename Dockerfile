# One image that builds everything and can either run the local tests or launch the EMR runs.
#   docker build -t dsp-ass2 .
#   docker run --rm dsp-ass2 test                      # local end-to-end test (no AWS)
#   docker run --rm --env-file .env dsp-ass2 launch    # start an EMR cluster (needs AWS credentials)
FROM maven:3.9-eclipse-temurin-17

RUN apt-get update -qq && apt-get install -y -qq --no-install-recommends python3 >/dev/null \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Download dependencies first so code changes do not re-download them.
COPY pom.xml ./
COPY launcher/pom.xml launcher/
RUN mvn -q -B dependency:go-offline && (cd launcher && mvn -q -B dependency:go-offline)

COPY . .

# Job jar (target/ass2-1.0.jar), Hadoop jars for local runs (lib/), launcher classes and its jars.
RUN mvn -q -B package \
    && cp target/ass2-1.0.jar target/ass2.jar \
    && mvn -q -B dependency:copy-dependencies -DincludeScope=provided -DoutputDirectory=lib \
    && cd launcher \
    && mvn -q -B compile dependency:copy-dependencies -DoutputDirectory=target/deps

ENTRYPOINT ["/app/docker/entrypoint.sh"]
CMD ["help"]
