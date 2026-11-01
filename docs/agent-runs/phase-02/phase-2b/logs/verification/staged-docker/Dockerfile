FROM eclipse-temurin:17.0.20.1_1-jre AS stage0
LABEL snp-multi-stage="intermediate"
LABEL snp-multi-stage-id="7933b53a-2473-452a-a63a-4f31d0e902a0"
WORKDIR /opt/docker
COPY 1/opt /1/opt
COPY 2/opt /2/opt
COPY 4/opt /4/opt
USER root
RUN ["chmod", "-R", "u=rX,g=rX", "/1/opt/docker"]
RUN ["chmod", "-R", "u=rX,g=rX", "/2/opt/docker"]
RUN ["chmod", "-R", "u=rX,g=rX", "/4/opt/docker"]

FROM eclipse-temurin:17.0.20.1_1-jre AS mainstage
USER root
RUN id -u scholarchain 1>/dev/null 2>&1 || (( getent group 0 1>/dev/null 2>&1 || ( type groupadd 1>/dev/null 2>&1 && groupadd -g 0 root || addgroup -g 0 -S root )) && ( type useradd 1>/dev/null 2>&1 && useradd --system --create-home --uid 1001 --gid 0 scholarchain || adduser -S -u 1001 -G root scholarchain ))
WORKDIR /opt/docker
COPY --from=stage0 --chown=scholarchain:root /1/opt/docker /opt/docker
COPY --from=stage0 --chown=scholarchain:root /2/opt/docker /opt/docker
COPY --from=stage0 --chown=scholarchain:root /4/opt/docker /opt/docker
USER 1001:0
ENTRYPOINT ["/opt/docker/bin/services"]
CMD []
