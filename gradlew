#!/bin/sh
# Gradle wrapper launcher. The bundled bootstrap obtains the pinned Gradle distribution.
DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
exec java ${JAVA_OPTS:-} -jar "$DIR/gradle/wrapper/gradle-wrapper.jar" "$@"
