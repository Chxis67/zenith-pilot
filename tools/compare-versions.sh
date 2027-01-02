#!/bin/bash
# compare-versions.sh [--quick] <old> [new]: flies two versions through the same made-up worlds and says which one does better.
# A version is a commit, a tag, a branch, or a folder with a copy of the repository, taken as it is now. Without a new one it is this folder.
# Ends with 0 when the new one isn't clearly worse, 1 when it is, 2 when they couldn't be compared. More in docs/COMPARE-VERSIONS.md.
# All that it starts runs below the other programs on the PC.
[ -n "$COMPARING" ] || COMPARING=1 exec nice -n 10 bash "$0" "$@"
mode=full; [ "$1" = --quick ] && { mode=quick; shift; }
here=$(cd "$(dirname "$0")/.." && pwd)
fail() { echo "$*" >&2; exit 2; }
[ -n "$1" ] && [ $# -le 2 ] || fail "Use: tools/compare-versions.sh [--quick] <old version> [new version]"
java=${JAVA_HOME:+$JAVA_HOME/bin/}
"${java}javac" --version 2>/dev/null | grep -qE ' (2[1-9]|[3-9][0-9])' || fail "This needs a JDK of Java 21 or newer, in JAVA_HOME or in the PATH."
sep=:
case $(uname) in MINGW* | MSYS* | CYGWIN*) sep=';' here=$(cygpath -m "$here") ;; esac
work=$here/build/compare old=$1 new=${2:-$here}
mkdir -p "$work" && mkdir "$work/running" 2>/dev/null || fail "Another comparison is running. If not, delete $work/running."
trap 'rm -rf "$work/running"' EXIT

# Puts a version into a clean folder and says what it is called. Never changes the folder or the branch it comes from.
unpack() (
    into=$work/$1 from=$here
    rm -rf "$into" && mkdir -p "$into" || exit 1
    if what=$(git -C "$here" rev-parse --verify --quiet "$2^{commit}"); then name=$(git -C "$here" log -1 --format='%h %s' "$what")
    else
        from=$(cd "$2" 2>/dev/null && pwd) || { echo "There is no version $2." >&2; exit 1; }
        name=$(git -C "$from" log -1 --format='%h %s') || exit 1
        # With an index and a store of its own, files that aren't committed come along and nothing there changes.
        GIT_ALTERNATE_OBJECT_DIRECTORIES=$(git -C "$from" rev-parse --path-format=absolute --git-path objects)
        export GIT_ALTERNATE_OBJECT_DIRECTORIES GIT_OBJECT_DIRECTORY=$work/running/objects GIT_INDEX_FILE=$work/running/index
        mkdir -p "$GIT_OBJECT_DIRECTORY"
        git -C "$from" read-tree HEAD && git -C "$from" -c core.safecrlf=false add -A && what=$(git -C "$from" write-tree) || exit 1
        git -C "$from" diff --quiet HEAD "$what" || name="the folder $(basename "$from") as it is now, after $name"
    fi
    git -C "$from" archive "$what" | tar -x -C "$into" && echo "$name"
)

build() {
    echo "Building the $1 version: $2"
    (cd "$work/$1" && bash gradlew -I "$here/tools/classpath.init.gradle.kts" classpathForMeasuring --no-daemon --max-workers=4 --priority=low -Dorg.gradle.jvmargs=-Xmx768m --console=plain > build.txt 2>&1) && return
    tail -30 "$work/$1/build.txt" >&2
    return 1
}

# Compiles the measuring code against the classes of a version, and runs it.
measure() {
    local at=$work/$1 part
    echo "Measuring the $1 version"
    mkdir -p "$at/measure"
    echo "-nowarn -implicit:class -encoding UTF-8 -d \"$at/measure\" -sourcepath \"$ruler/src/measure/java$sep$ruler/src/test/java\" -cp \"$at/measure$sep$(cat "$at/build/classpath.txt")\"" > "$at/javac.txt"
    echo "-Xmx1g -XX:+UseSerialGC -XX:ActiveProcessorCount=4 -cp \"$at/measure$sep$(cat "$at/build/classpath.txt")\"" > "$at/java.txt"
    local code=$ruler/src/measure/java/dev/chxis/zenithpilot
    "${java}javac" "@$at/javac.txt" "$code"/measure/*.java 2> "$at/measure.txt" || { cat "$at/measure.txt" >&2; return 1; }
    # All at once is faster. When something doesn't fit an old version, only the parts that do.
    "${java}javac" "@$at/javac.txt" "$code"/*/*Measure.java 2> /dev/null || for part in "$code"/*/*Measure.java; do
        "${java}javac" "@$at/javac.txt" "$part" 2> "$at/measure.txt" || { echo "   can't measure $(basename "$part" Measure.java):"; grep -m 3 -E 'error:|symbol:|required:' "$at/measure.txt" | sed 's/.*error:/     /'; }
    done
    "${java}java" "@$at/java.txt" dev.chxis.zenithpilot.measure.Measure "$work/$1.json" "$2" $mode 4
}

oldName=$(unpack old "$old") && newName=$(unpack new "$new") || fail "Couldn't get the two versions."
build old "$oldName" && build new "$newName" || fail "That version doesn't build."
# The same measuring code for both: that of the new version, because it fits that one. Versions from before there was any use the one in this folder.
ruler=$work/new
[ -d "$ruler/src/measure" ] || { ruler=$here; echo "The new version has no measuring code yet, so that of this folder is used."; }
measure old "$oldName" && measure new "$newName" || fail "Measuring failed."
"${java}java" "@$work/new/java.txt" dev.chxis.zenithpilot.measure.Compare "$work/old.json" "$work/new.json"
