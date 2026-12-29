#!/bin/bash
# Small fixes that let the old Three Rings libraries work with the newer versions we use.
# Usage: patch-sources.sh SOURCES_DIR
set -euo pipefail
cd "$1"

# replace FILE FROM TO: replaces text that must be there
replace () {
    FROM="$2" TO="$3" perl -0pi -e '
        BEGIN { $found = 0 }
        $found += s/\Q$ENV{FROM}\E/$ENV{TO}/g;
        END { die "Could not find what to change in $ARGV\n" unless $found }' "$1"
}

O=orth/src/main/java/com/threerings/orth
W=whirled-sdk/libraries/whirled/src/main/java/com/whirled

# parent classes no longer have constructors without arguments
for name in OrthName AuthName; do
    file=$(find $O -name $name.java)
    perl -0pi -e "s/(public $name \(\)\s*\{\n)/\$1        super(null);\n/" "$file"
    grep -q 'super(null);' "$file"
done
perl -0pi -e 's/(public PropertySetEvent \(\)\s*\{\n)/$1        super(0, null);\n/' \
    $W/game/data/PropertySetEvent.java
grep -q 'super(0, null);' $W/game/data/PropertySetEvent.java

# observer lists are now made by factory methods
replace $W/game/client/GameObjectImpl.java \
    'new ObserverList<Object>(ObserverList.SAFE_IN_ORDER_NOTIFY)' 'ObserverList.newSafeInOrder()'
replace $W/game/client/GameObjectImpl.java 'if (!_listeners.contains(obj)) {' '{'
replace $W/remix/data/EditableDataPack.java \
    'new ObserverList<ChangeListener>(ObserverList.FAST_UNSAFE_NOTIFY)' \
    'ObserverList.newFastUnsafe()'

# services now say what kind of client calls them
for kind in InvocationMarshaller InvocationService; do
    grep -rlE "extends $kind\$" $O $W | while read -r file; do
        sed -i -E "s/extends $kind\$/extends $kind<ClientObject>/" "$file"
        grep -q 'import com.threerings.presents.data.ClientObject;' "$file" ||
            sed -i '0,/^package .*;/s//&\n\nimport com.threerings.presents.data.ClientObject;/' "$file"
    done
done

# this one wants something from Flex 4, but Whirled is built with Flex 3
file=orth/src/main/as/com/threerings/orth/room/client/EntityMediaContainer.as
sed -i -e '/import mx.core.FlexGlobals;/d' -e '/import mx.managers.IMarshalSystemManager;/d' $file
perl -0pi -e 's/        var app :Application = .*?msm\.addChildBridge\(_bridge, this\);/        Object(Application.application.systemManager).addChildBridge(_bridge, this);/s' $file
grep -q 'Object(Application.application.systemManager)' $file
