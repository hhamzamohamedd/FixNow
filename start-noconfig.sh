#!/bin/sh

# noconfig Free apps have 256 MB total memory. Keep the JVM below that limit.
exec java \
  -Xms64m \
  -Xmx96m \
  -Xss256k \
  -XX:MaxMetaspaceSize=64m \
  -XX:ReservedCodeCacheSize=32m \
  -XX:MaxDirectMemorySize=16m \
  -XX:+UseSerialGC \
  -jar target/fixnow-0.0.1-SNAPSHOT.jar
