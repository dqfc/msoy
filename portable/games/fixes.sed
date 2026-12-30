# Classes that moved to another package after some of the games and items were made
s/com\.threerings\.util\.HashMap\b/com.threerings.util.maps.HashMap/
s/com\.threerings\.flash\.ColorUtil\b/com.threerings.display.ColorUtil/
s/com\.threerings\.flash\.MathUtil\b/com.threerings.util.MathUtil/
s/com\.threerings\.flash\.SimpleTextButton\b/com.threerings.ui.SimpleTextButton/
s/com\.threerings\.flash\.KeyRepeatLimiter\b/com.threerings.ui.KeyRepeatLimiter/
s/com\.threerings\.util\.KeyboardCodes\b/com.threerings.ui.KeyboardCodes/
s/com\.whirled\.contrib\.EventHandlerManager\b/com.threerings.util.EventHandlerManager/
s/com\.whirled\.contrib\.EventHandlers\b/com.threerings.util.EventHandlers/
s/flash\.event\.KeyboardEvent\b/flash.events.KeyboardEvent/
# Starfight clips its picture with a shape that it then removes, which Ruffle doesn't handle. It
# also clips it another way, so this isn't needed.
/^ *_center\.mask = mask;$/d
s/com\.threerings\.flash\.\(FrameSprite\|Siner\|DisplayUtil\)\b/com.threerings.display.\1/
s/com\.threerings\.flash\.TextFieldUtil\b/com.threerings.text.TextFieldUtil/
