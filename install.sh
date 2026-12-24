#!/bin/sh
if test -x /usr/xpg4/bin/sh && test "${FC_POSIX_SH-}" != 1; then
    FC_POSIX_SH=1; export FC_POSIX_SH
    exec /usr/xpg4/bin/sh "$0" "$@"
fi
unset FC_POSIX_SH
set -eu
ROOT=${1:-.}
JAR=target/fpmbuild-java-0.0.1.jar
if [ ! -f "$JAR" ]; then echo "Build first: mvn clean package" >&2; exit 1; fi
mkdir -p "$ROOT/.fpmbuild"
cp "$JAR" "$ROOT/.fpmbuild/fpmbuild-java.jar"
cat > "$ROOT/.fpmbuild/fpmbuild" <<'SH'
#!/bin/sh
if test -x /usr/xpg4/bin/sh && test "${FC_POSIX_SH-}" != 1; then
    FC_POSIX_SH=1; export FC_POSIX_SH
    exec /usr/xpg4/bin/sh "$0" "$@"
fi
unset FC_POSIX_SH
set -eu
{
    echo "We trust you have received the usual lecture from the local System"
    echo "Administrator. It usually boils down to these three things:"
    echo "	#1) Respect the privacy of others."
    echo "	#2) Think before you type."
    echo "	#3) With great power comes great responsibility."
} >&2
DIR=$(CDPATH= cd "$(dirname "$0")" && pwd)
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$DIR/fpmbuild-java.jar" "$@"
SH
chmod +x "$ROOT/.fpmbuild/fpmbuild"
echo "Installed Java FPMBuild into $ROOT/.fpmbuild"
