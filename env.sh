# source this: `source env.sh`
export JAVA_HOME="$(cd "$(dirname "${BASH_SOURCE[0]:-$0}")" && pwd)/.tools/jdk-21.0.13.1+2/Contents/Home"
export PATH="$JAVA_HOME/bin:$(cd "$(dirname "${BASH_SOURCE[0]:-$0}")" && pwd)/.tools/apache-maven-3.9.9/bin:$PATH"
