#!/bin/bash
# Stops Flash movies from running scripts of their own in the page. As it comes, Ruffle evaluates
# any text a movie passes to ExternalInterface, and opens javascript: links. People can upload
# movies here, so that would let an avatar take over the account of anyone who looks at it. We send
# both through the checks in pages/js/flash.js instead.
# Usage: patch-ruffle.sh RUFFLE_JS
set -euo pipefail

perl -0pi -e '
    my $calls = s/return new Function\(`return \(\$\{(\w+)\}\)\(\.\.\.arguments\);`\)\(\.\.\.(\w+)\)/return window.WhirledFlash.call($1,$2)/g;
    my $visits = s/(__wbg_assign_\w+:function\(\)\{return \w+\(function\((?:\w+,?)+\)\{[^{}]*?\.assign\()(\w+\(\w+,\w+\))\)/$1window.WhirledFlash.safeURL($2))/g;
    my $opens = s/(__wbg_open_\w+:function\(\)\{return \w+\(function\((?:\w+,?)+\)\{let \w+=[^{};]*?\.open\()(\w+\(\w+,\w+\)),/$1window.WhirledFlash.safeURL($2),/g;
    # there is one of the first, and one of each of the others for each of the two kinds of browser
    die "This is not the version of Ruffle we know how to make safe ($calls, $visits, $opens)\n"
        unless $calls == 1 && $visits == 2 && $opens == 2 && !/new Function\(/;

    # without a graphics card, Ruffle warns that it may be slow; once is enough, not on each button
    s/openHardwareAccelerationModal\(\)\{/$&if(this.container.clientHeight<200)return;/;
' "$1"
