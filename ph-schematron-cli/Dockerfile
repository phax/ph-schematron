#
# Copyright (C) 2026 Philip Helger (www.helger.com)
# philip[at]helger[dot]com
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#         http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

# Dockerfile for the ph-schematron command line client
# Downloads the shaded JAR of a released version from the GitHub release - a local build is never used.
#   docker build --build-arg VERSION=<version> .   (or use docker/build-all.sh)

FROM eclipse-temurin:25-jre

LABEL maintainer="Philip Helger <philip@helger.com>"
LABEL org.opencontainers.image.title="ph-schematron"
LABEL org.opencontainers.image.description="Command line client of ph-schematron to validate XML with Schematron"
LABEL org.opencontainers.image.url="https://github.com/phax/ph-schematron"
LABEL org.opencontainers.image.licenses="Apache-2.0"

# Block the compromised eMudhra intermediate CA certificates (16 certificates, including the
# ones cross-signed by Sectigo AAA), see https://github.com/phax/phoss-ap/issues/115
# Source: https://emudhra.we-have-a-problem.com/impacted-intermediates.json
# The hashes are appended to the JDK "blocked.certs" file. This is idempotent, so it stays
# harmless once the base image ships a JDK that already blocks them.
RUN BLOCKED="$JAVA_HOME/lib/security/blocked.certs" && \
    grep -q 42C4ACCD12C4F59597925E1A08A7A90102608543809308D50EC427E118BA1493 "$BLOCKED" || \
      { echo >> "$BLOCKED" && \
        printf '%s\n' \
          '# eMudhra compromised intermediate CAs (disclosed 2026-10-20)' \
          '42C4ACCD12C4F59597925E1A08A7A90102608543809308D50EC427E118BA1493' \
          '45A883F349AEDFD5F3A649B5498FFB121712BA8B448F3F2A91DBC5A766FCDDBE' \
          '98B896625C0C230ADEEC3EB2CF6AAD5001ECF9156A68644E82374CE5833BC25B' \
          '5F1DED4DD590AF74631290CF073B122A2AAC6A1FA479778A0BD43579BD832699' \
          'E7568FE6E12331F4FD7DE61DA4C7559D0F8EB192A218D4741A3BA75184333838' \
          '579480AEA166290BD3C643589E795FC0D0E54E86505D180F1DFF99EFD3199512' \
          '0164D7CEAE5BB909C272AF151FF44B1177AE9B47D9424B94F1D9558C30934D19' \
          '62B7F9868263F72F6911FC78CEAF72C1979158B7368BF648683BB2AA39B02E72' \
          'CB6E15165AC802E9B3F993F16C25D41F4E81C21EBDE71AE1B012AC00BF9C7C3F' \
          '7485B51C0ED192878FA1D2F948FB529AE1842CC5086C4B67F7BE5B2039DE9489' \
          '432EC25F0D28DE9006D97BF752F17BBB2CD41F669933FCB072D9A1148D0261F3' \
          'FD9D5C2DBBD4995AB69B8D50C439D9527B00529199C2FD01B2174EB58F07021F' \
          '9E39DE2881273ACC225A149C72BA3E0F51424963669AB633EE1DC7DF5DB067B4' \
          'A496E23AC0CAB8155FC9B117B97EAE368EFCBB9041AEC8804D5A308D2D01C2D8' \
          '4B2460A466F95FD40113BCDCCA2CEB29B3B093921DE45474DA7DF48874C630B1' \
          '84112972B8E59D14560AE7E7119654474AAD119990CF3722BFC1E3B91615E1FD' >> "$BLOCKED"; }

# The version to package - the JAR is always downloaded from the GitHub release, never taken from a local
# build, so that no local files end up in the image
# It is required: "${VERSION:?}" in the URL below fails the build if it is not set
ARG VERSION
LABEL org.opencontainers.image.version="${VERSION}"
# Create the folder first - otherwise ADD creates it with the mode of "--chmod" (no x bit), so that
# a non-root user ("--user") cannot read the JAR
RUN mkdir -p /opt/ph-schematron
ADD --chmod=0444 https://github.com/phax/ph-schematron/releases/download/ph-schematron-parent-pom-${VERSION:?}/ph-schematron-cli-${VERSION}-shaded.jar /opt/ph-schematron/ph-schematron-cli.jar

# Training run for the AOT cache of JDK 25 (classes loaded and linked ahead of time - faster start of every run):
# one Schematron validation with test files of this release. The JVM options must be the same as in the ENTRYPOINT, otherwise the JVM may not use the cache.
ADD https://raw.githubusercontent.com/phax/ph-schematron/ph-schematron-parent-pom-${VERSION}/ph-schematron-cli/src/test/resources/external/levels/levels.sch /tmp/training/levels.sch
ADD https://raw.githubusercontent.com/phax/ph-schematron/ph-schematron-parent-pom-${VERSION}/ph-schematron-cli/src/test/resources/external/levels/valid.xml /tmp/training/valid.xml
RUN cd /tmp/training \
  && java -XX:-UseBASE64Intrinsics -Djava.security.egd=file:/dev/urandom -XX:MinRAMPercentage=50 -XX:MaxRAMPercentage=80 \
       -XX:AOTCacheOutput=/opt/ph-schematron/ph-schematron.aot -jar /opt/ph-schematron/ph-schematron-cli.jar validate -s levels.sch valid.xml \
  && cd / && rm -rf /tmp/training \
  && chmod 0444 /opt/ph-schematron/ph-schematron.aot

# Mount the files to work on here, e.g. "-v $PWD:/data"
WORKDIR /data

# Disable the HotSpot Base64 intrinsic as mitigation for CVE-2026-114938 ("Java2Shell")
# Min/MaxRAMPercentage: the maximum heap if a memory limit is set (below / above 250 MB) - the JVM is the only process
ENTRYPOINT ["java", \
            "-XX:-UseBASE64Intrinsics", \
            "-Djava.security.egd=file:/dev/urandom", \
            "-XX:MinRAMPercentage=50", \
            "-XX:MaxRAMPercentage=80", \
            "-XX:AOTCache=/opt/ph-schematron/ph-schematron.aot", \
            "-jar", "/opt/ph-schematron/ph-schematron-cli.jar"]
