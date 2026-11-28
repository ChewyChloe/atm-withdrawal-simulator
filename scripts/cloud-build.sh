#!/usr/bin/env bash
# Cloud-only helper. Windows users use mvnw.cmd directly.
set -euo pipefail
cd /workspace/atm-withdrawal-simulator
if [ ! -x /workspace/tools/java-21/bin/javac ]; then
  mkdir -p /workspace/tools
  curl -fL 'https://deb.debian.org/debian/pool/main/o/openjdk-21/openjdk-21-jdk-headless_21.0.13+9-1~deb13u2_amd64.deb' -o /tmp/atm-jdk.deb
  echo 'fc39e84c52e86abb9e335bdf7bcec37a5fafbcb2eb4aa4893bd5ceec7dc941d2  /tmp/atm-jdk.deb' | sha256sum -c -
  dpkg-deb -x /tmp/atm-jdk.deb /workspace/tools/atm-jdk-package
  cp -a /usr/lib/jvm/java-21-openjdk-amd64 /workspace/tools/java-21
  cp -a /workspace/tools/atm-jdk-package/usr/lib/jvm/java-21-openjdk-amd64/. /workspace/tools/java-21/
fi
export JAVA_HOME=/workspace/tools/java-21
export MAVEN_USER_HOME=/workspace/.m2
python3 - <<'PYSETTINGS'
import os, urllib.parse, pathlib, xml.sax.saxutils
p=urllib.parse.urlparse(os.environ.get('HTTPS_PROXY',''))
if p.username or p.password:
    raise RuntimeError('Use the managed credential-free proxy route; do not persist proxy credentials.')
proxy=''
if p.hostname:
    proxy=f'<proxies><proxy><id>cloud</id><active>true</active><protocol>http</protocol><host>{xml.sax.saxutils.escape(p.hostname)}</host><port>{p.port or 80}</port><nonProxyHosts>localhost|127.0.0.1</nonProxyHosts></proxy></proxies>'
pathlib.Path('/workspace/maven-settings.xml').write_text('<settings>'+proxy+'<localRepository>/workspace/.m2/repository</localRepository></settings>')
PYSETTINGS
"$JAVA_HOME/bin/javac" -version
./mvnw -s /workspace/maven-settings.xml -B verify
