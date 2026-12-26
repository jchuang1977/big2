FROM gradle:8.11.1-jdk17 AS build
WORKDIR /src
COPY . .
RUN gradle :server:installDist --no-daemon
FROM eclipse-temurin:17-jre
WORKDIR /opt/big2
COPY --from=build /src/server/build/install/server/ ./
ENV BIG2_BIND=0.0.0.0 BIG2_DATA=/data PORT=8787
VOLUME /data
EXPOSE 8787
ENTRYPOINT ["bin/server"]
