#!/usr/bin/env bash
# Local checks only. The course Makefile and submission contents stay unchanged.
set -euo pipefail
cd "$(dirname "$0")/.."
export ANTLR_JAR="${ANTLR_JAR:-$PWD/libs/antlr-4.13.2-complete.jar}"
make test

# Check compiled package dependencies, including fully qualified references.
jdeps -q -filter:package --class-path "$ANTLR_JAR" target/project.jar | awk '
    $2 == "->" && $3 ~ /^impl(\.|$)/ {
        if ($1 == "impl.ir" ||
            ($1 == "impl.analysis" && $3 != "impl.ir") ||
            ($1 == "impl.verify" && $3 != "impl.ir" && $3 != "impl.analysis")) {
            print "[FAIL] Unexpected dependency", $1, "->", $3 > "/dev/stderr"
            failed = 1
        }
    }
    END { exit failed }
'
echo '[PASS] IR, analysis and verifier dependencies'

"${JAVA:-java}" -cp target/project.jar src/test/java/impl/ArchitectureTest.java --emit-ir |
    opt-19 -passes=verify -disable-output
echo '[PASS] Architecture tests and LLVM verification'
