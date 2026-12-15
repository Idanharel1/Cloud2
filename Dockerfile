# One image that builds the job jar and the launcher, and launches the EMR runs.
#   docker build -t dsp-ass2 .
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

# Job jar, launcher classes and its jars.
RUN ./docker/entrypoint.sh build

ENTRYPOINT ["/app/docker/entrypoint.sh"]
CMD ["help"]
