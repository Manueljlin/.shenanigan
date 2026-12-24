#
    barebones vi keymap
    supported:

    move     h j k l  w b e  0 ^ $  { }  g g  G  /
    insert   i a I A o O    ESC back to normal
    edit     x X s D C  p P  u C-r
             d|c|y + d|c|y (the line), w, e, l, $, { }
    visual   v V, then d x c s y p, ESC


    how it works:

    Each mode is a layer (a keymap) on the buffer, stacked in this order.
    A key missing from the top one is looked up in the next one down.

    vi-visual or vi-visual-line    while selecting
    vi-normal                      gone while inserting
    vi-insert                      always there, only has ESC


    words used below:

    contents     a buffer's text
    caret        position in contents (a byte offset)
    line-start   position of a line's first character
    line-end     position of a line's newline (or the end of contents)



let vi-insert-map      = (cmd.keymap editor)
let vi-normal-map      = (cmd.keymap editor)
let vi-visual-map      = (cmd.keymap editor)
let vi-visual-line-map = (cmd.keymap editor)

let NEWLINE = 10:i8



#~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~#
    Text positions

    These only compute positions, they don't move or edit anything

fn vi-next-word (contents caret)
    """"Start of next word
    let size = (countof contents)
    if (caret >= size) (return size)

    # 0 newline, 1 space, 2 word, more: punctuation
    let class-at = (inline (position) (text.char-class ((contents @ position) as u8)))
    let caret-class = (class-at caret)

    # skip the rest of the word (or punctuation) under the caret...
    let word-end =
        loop (position = (copy caret))
            if ((position < size) and (caret-class > 1) and ((class-at position) == caret-class))
                repeat (position + 1)
            else (break position)

    # ...then the spaces and newlines after it
    loop (position = word-end)
        if ((position < size) and ((class-at position) <= 1)) (repeat (position + 1))
        else (break position)


fn vi-next-paragraph (contents caret)
    """"Next blank line after caret's paragraph or end
    let size = (countof contents)
    loop (line-start in-paragraph? = (text.line-start contents caret) false)
        let blank? = (text.blank-line? contents line-start)
        if (blank? and in-paragraph?) (break line-start)

        let line-end = (text.line-end contents line-start)
        if (line-end >= size) (break size)

        repeat (line-end + 1) (in-paragraph? or (not blank?))


fn vi-previous-paragraph (contents caret)
    """"Blank line before caret's paragraph or start
    loop (line-start in-paragraph? = (text.line-start contents caret) false)
        let blank? = (text.blank-line? contents line-start)
        if (blank? and in-paragraph?) (break line-start)
        if (line-start == 0) (break 0:usize)

        repeat (text.line-start contents (line-start - 1)) (in-paragraph? or (not blank?))


fn vi-next-line-start (contents caret)
    """"Start of the line below or end
    min (countof contents) ((text.line-end contents caret) + 1)



#~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~#
    Modes

fn vi-buffer (editor)
    """"Buffer being edited
    copy ((editor @ 0) . live)


fn vi-in? (editor layer-name)
    """"Is this layer on in the buffer?
    for buffer-layer in ((editor @ 0) . live . layers)
        if (buffer-layer.name == layer-name) (return true)
    false


fn vi-add-layer! (editor layer-name keymap)
    layer.add! editor (vi-buffer editor) layer-name
        Layer (tier = TIER_TOGGLE) (keymap = (copy keymap))
    ;


fn vi-leave-visual! (editor)
    let buffer = (vi-buffer editor)
    layer.remove! editor buffer "vi-visual"
    layer.remove! editor buffer "vi-visual-line"
    cursor.clear-anchor! editor
    ;


fn vi-insert! (editor)
    vi-leave-visual! editor
    layer.remove! editor (vi-buffer editor) "vi-normal"
    ui.message! editor "-- INSERT --"
    ;


cmd.define! editor "vi.nothing" "Not bound in vi's normal mode."
    fn (editor) ;


cmd.define! editor "vi.insert" "Insert before the cursor (i)." vi-insert!


cmd.define! editor "vi.normal" "Back to normal mode (ESC)."
    capture (editor) {vi-normal-map}
        vi-leave-visual! editor

        if (not (vi-in? editor "vi-normal"))
            # leaving insert steps back onto the last character typed
            let buffer = (vi-buffer editor)
            if (buffer.point > (text.line-start buffer.text buffer.point))
                cursor.backward-char editor
            vi-add-layer! editor "vi-normal" vi-normal-map

        ui.message! editor "-- NORMAL --"
        ;


cmd.define! editor "vi.visual" "Select by characters (v)."
    capture (editor) {vi-visual-map}
        vi-leave-visual! editor
        cursor.set-anchor! editor false
        vi-add-layer! editor "vi-visual" vi-visual-map
        ui.message! editor "-- VISUAL --"
        ;



#~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~#
    Selecting lines (V)

    A selection goes from the anchor (where it started) to the caret.
    To always cover whole lines:

    going down   anchor at the start of the first line, caret after the last
    going up     anchor after the first line, caret at the start of the last

fn vi-select-lines! (editor direction)
    """"Move the selection's last line: 1 down, -1 up, 0 only makes it whole
    let buffer = (vi-buffer editor)
    let contents = buffer.text
    let caret anchor = (copy buffer.point) (copy buffer.anchor)

    # line where the selection started, and line where it ends now
    let first-line = (text.line-start contents (? (caret >= anchor) anchor (anchor - 1)))
    let last-line = (text.line-start contents (? (caret > anchor) (caret - 1) caret))

    let line-below? = ((text.line-end contents last-line) < (countof contents))
    let line-above? = (last-line > 0)
    let new-last-line =
        if ((direction > 0) and line-below?) (vi-next-line-start contents last-line)
        elseif ((direction < 0) and line-above?) (text.line-start contents (last-line - 1))
        else last-line

    if (new-last-line >= first-line)
        buffer.anchor = first-line
        cursor.set! editor buffer (vi-next-line-start contents new-last-line)
    else
        buffer.anchor = (vi-next-line-start contents first-line)
        cursor.set! editor buffer new-last-line
    ;


cmd.define! editor "vi.visual-line" "Select whole lines (V)."
    capture (editor) {vi-visual-line-map}
        vi-leave-visual! editor
        cursor.beginning-of-line editor
        cursor.set-anchor! editor false
        vi-select-lines! editor 0
        vi-add-layer! editor "vi-visual-line" vi-visual-line-map
        ui.message! editor "-- VISUAL LINE --"
        ;


cmd.define! editor "vi.line-down" "One more line below (j in V)."
    fn (editor) (vi-select-lines! editor 1)


cmd.define! editor "vi.line-up" "One more line above (k in V)."
    fn (editor) (vi-select-lines! editor -1)



#~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~#
    Operators (d c y)

    All three copy the text first. Whole lines are always copied with a
    newline at the end, that's how paste knows they're lines.

let DELETE CHANGE YANK = 0 1 2


fn vi-operate! (editor operator start end lines?)
    """"Delete, change or yank the text from start to end. lines?: it's whole lines
    let buffer = (vi-buffer editor)
    let size = (countof buffer.text)
    let ends-in-newline? = ((end > start) and ((buffer.text @ (end - 1)) == NEWLINE))

    local copied = (String)
    for position in (range start end)
        'append copied (buffer.text @ position)
    if (lines? and (not ends-in-newline?)) (copied ..= "\n")
    if ((countof copied) > 0) (clip.set! editor copied)

    vi-leave-visual! editor

    if (operator == YANK)
        cursor.set! editor buffer start
        return;

    if (lines? and (operator == CHANGE))
        # keep the newline, to type in the emptied line
        cursor.delete-range! editor start (? ends-in-newline? (end - 1) end)
    elseif (lines? and (end == size) and (not ends-in-newline?) and (start > 0))
        # the last line has no newline: delete the one before it instead
        cursor.delete-range! editor (start - 1) end
        cursor.beginning-of-line editor
    else
        cursor.delete-range! editor start end

    if (operator == CHANGE) (vi-insert! editor)
    ;


#
    vi-define-operators! "word" ... makes vi.delete-word, vi.change-word and
    vi.yank-word.

    find-range takes contents and caret, and returns where the text to
    operate on starts and ends, in any order.
inline vi-define-operators! (target doc lines? find-range)
    inline define-operator! (verb verb-doc operator)
        cmd.define! editor (.. "vi." verb "-" target) (.. verb-doc " " doc)
            fn (editor)
                let buffer = (vi-buffer editor)
                let from to = (find-range buffer.text (copy buffer.point))
                vi-operate! editor operator (min from to) (max from to) lines?

    define-operator! "delete" "Delete" DELETE
    define-operator! "change" "Change" CHANGE
    define-operator! "yank"   "Copy"   YANK


vi-define-operators! "line" "the line." true
    inline (contents caret)
        _ (text.line-start contents caret) (vi-next-line-start contents caret)


vi-define-operators! "word" "to the next word." false
    inline (contents caret)
        # on the last word of a line stop at its end, like vim
        # (at the end already: take the newline)
        let line-end = (text.line-end contents caret)
        let next-char = (min (countof contents) (caret + 1))
        _ caret (min (vi-next-word contents caret) (max line-end next-char))


vi-define-operators! "word-end" "to the end of the word." false
    inline (contents caret)
        _ caret (text.forward-word contents caret)


vi-define-operators! "char" "one character." false
    inline (contents caret)
        _ caret (min (text.forward-char contents caret) (text.line-end contents caret))


vi-define-operators! "to-line-end" "to the end of the line." false
    inline (contents caret)
        _ caret (text.line-end contents caret)


vi-define-operators! "paragraph" "to the next blank line." false
    inline (contents caret)
        _ caret (vi-next-paragraph contents caret)


vi-define-operators! "paragraph-back" "back to the previous blank line." false
    inline (contents caret)
        _ caret (vi-previous-paragraph contents caret)


cmd.define! editor "vi.delete-char-before" "Delete the character before the cursor (X)."
    fn (editor)
        let buffer = (vi-buffer editor)
        let caret = (copy buffer.point)
        if (caret > (text.line-start buffer.text caret))
            vi-operate! editor DELETE (text.backward-char buffer.text caret) caret false


# the same, on what's selected in v and V
inline vi-define-selection-operator! (name doc operator lines?)
    cmd.define! editor name doc
        fn (editor)
            let start end = (cursor.selection editor)
            vi-operate! editor operator start end lines?

vi-define-selection-operator! "vi.delete-selection" "Delete the selection."      DELETE false
vi-define-selection-operator! "vi.change-selection" "Change the selection."      CHANGE false
vi-define-selection-operator! "vi.yank-selection"   "Copy the selection."        YANK   false
vi-define-selection-operator! "vi.delete-lines"     "Delete the selected lines." DELETE true
vi-define-selection-operator! "vi.change-lines"     "Change the selected lines." CHANGE true
vi-define-selection-operator! "vi.yank-lines"       "Copy the selected lines."   YANK   true



#~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~#
    Pasting

fn vi-paste-lines! (editor lines below?)
    """"Paste whole lines above or below the caret's line
    let buffer = (vi-buffer editor)
    let size = (countof buffer.text)
    let target =
        if below? (vi-next-line-start buffer.text buffer.point)
        else (text.line-start buffer.text buffer.point)

    let after-unfinished-line? =
        and below? (target == size)
            (size == 0) or ((buffer.text @ (size - 1)) != NEWLINE)

    cursor.set! editor buffer target
    if after-unfinished-line?
        # the last line has no newline to paste after, so the pasted text's
        # own newline goes in front of it instead of at the end
        local newline-first = (String "\n")
        for position in (range ((countof lines) - 1))
            'append newline-first (lines @ position)
        cursor.insert! editor newline-first
        cursor.set! editor buffer (target + 1)
    else
        cursor.insert! editor lines
        cursor.set! editor buffer target
    ;


fn vi-paste! (editor after?)
    local pasted = (clip.get editor)
    let size = (countof pasted)
    if (size == 0) (return)

    if ((pasted @ (size - 1)) == NEWLINE)
        vi-paste-lines! editor pasted after?
        return;

    let buffer = (vi-buffer editor)
    let at-line-end? = (buffer.point >= (text.line-end buffer.text buffer.point))
    if (after? and (not at-line-end?)) (cursor.forward-char editor)
    cursor.insert! editor pasted
    cursor.backward-char editor   # onto the last character pasted
    ;


cmd.define! editor "vi.paste-after" "Paste after the cursor, or below for whole lines (p)."
    fn (editor) (vi-paste! editor true)


cmd.define! editor "vi.paste-before" "Paste before the cursor, or above for whole lines (P)."
    fn (editor) (vi-paste! editor false)


cmd.define! editor "vi.paste-over" "Replace the selection with the clipboard."
    fn (editor)
        cursor.insert! editor (clip.get editor)
        vi-leave-visual! editor



#~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~#
    Other ways into insert mode

cmd.define! editor "vi.append" "Insert after the cursor (a)."
    fn (editor)
        let buffer = (vi-buffer editor)
        if (buffer.point < (text.line-end buffer.text buffer.point))
            cursor.forward-char editor
        vi-insert! editor


cmd.define! editor "vi.insert-at-line-start" "Insert before the line's first character (I)."
    fn (editor)
        cursor.first-non-blank editor
        vi-insert! editor


cmd.define! editor "vi.append-at-line-end" "Insert at the end of the line (A)."
    fn (editor)
        cursor.end-of-line editor
        vi-insert! editor


cmd.define! editor "vi.open-below" "Open a line below (o)."
    fn (editor)
        cursor.end-of-line editor
        cursor.insert! editor (String "\n")
        vi-insert! editor


cmd.define! editor "vi.open-above" "Open a line above (O)."
    fn (editor)
        cursor.beginning-of-line editor
        cursor.insert! editor (String "\n")
        cursor.backward-char editor
        vi-insert! editor



#~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~#
    Motions

    The ones the editor doesn't have already

inline vi-define-motion! (name doc find-position)
    cmd.define! editor name doc
        fn (editor)
            let buffer = (vi-buffer editor)
            cursor.set! editor buffer (find-position buffer.text (copy buffer.point))

vi-define-motion! "vi.next-word"          "Start of the next word (w)."  vi-next-word
vi-define-motion! "vi.next-paragraph"     "The next blank line (})."     vi-next-paragraph
vi-define-motion! "vi.previous-paragraph" "The previous blank line ({)." vi-previous-paragraph



#~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~#
    Keys

    S- is shift: "S-g" is G. Symbols are for a US layout, "S-4" is $

inline normal-key (chord command) (cmd.bind! editor vi-normal-map chord command)


# in normal mode make sure unbound printable keys a-z A-Z 0-9 etc don't write
  to the buffer
for character in (range 33 127)
    let uppercase? = ((character >= 65) and (character <= 90))   # they're S- and the lowercase one
    if (not uppercase?)
        local chord = (String)
        'append chord (character as i8)
        normal-key chord "vi.nothing"
        normal-key (.. (String "S-") chord) "vi.nothing"

for chord in (keys.split-chords (String "SPC S-SPC RET BS DEL TAB"))
    normal-key chord "vi.nothing"


# ESC reaches keymaps as C-g
cmd.bind! editor vi-insert-map "C-g" "vi.normal"


# move
normal-key "h"   "cursor.backward-char"
normal-key "j"   "view.next-row"
normal-key "k"   "view.previous-row"
normal-key "l"   "cursor.forward-char"
normal-key "w"   "vi.next-word"
normal-key "b"   "cursor.backward-word"
normal-key "e"   "cursor.forward-word"
normal-key "0"   "cursor.beginning-of-line"
normal-key "S-6" "cursor.first-non-blank"       # ^
normal-key "S-4" "cursor.end-of-line"           # $
normal-key "S-[" "vi.previous-paragraph"        # {
normal-key "S-]" "vi.next-paragraph"            # }
normal-key "g g" "cursor.beginning-of-buffer"
normal-key "S-g" "cursor.end-of-buffer"
normal-key "/"   "search.line"

# insert
normal-key "i"   "vi.insert"
normal-key "a"   "vi.append"
normal-key "S-i" "vi.insert-at-line-start"
normal-key "S-a" "vi.append-at-line-end"
normal-key "o"   "vi.open-below"
normal-key "S-o" "vi.open-above"

# edit
normal-key "x"   "vi.delete-char"
normal-key "S-x" "vi.delete-char-before"
normal-key "s"   "vi.change-char"
normal-key "S-d" "vi.delete-to-line-end"
normal-key "S-c" "vi.change-to-line-end"
normal-key "p"   "vi.paste-after"
normal-key "S-p" "vi.paste-before"
normal-key "u"   "history.undo!"
normal-key "C-r" "history.redo!"

# visual
normal-key "v"   "vi.visual"
normal-key "S-v" "vi.visual-line"


# operators: d d, d w, c $...
inline operator-keys (operator-key verb)
    inline target-key (key target)
        normal-key (.. operator-key " " key) (.. "vi." verb "-" target)

    target-key operator-key "line"
    target-key "w"          "word"
    target-key "e"          "word-end"
    target-key "l"          "char"
    target-key "S-4"        "to-line-end"       # $
    target-key "S-["        "paragraph-back"    # {
    target-key "S-]"        "paragraph"         # }

operator-keys "d" "delete"
operator-keys "c" "change"
operator-keys "y" "yank"

# vim's exception: cw leaves the space after the word
normal-key "c w" "vi.change-word-end"


# visual modes; target is "selection" or "lines"
inline visual-keys (keymap target)
    inline visual-key (chord command) (cmd.bind! editor keymap chord command)

    visual-key "C-g" "vi.normal"                # ESC
    visual-key "d"   (.. "vi.delete-" target)
    visual-key "x"   (.. "vi.delete-" target)
    visual-key "c"   (.. "vi.change-" target)
    visual-key "s"   (.. "vi.change-" target)
    visual-key "y"   (.. "vi.yank-" target)
    visual-key "p"   "vi.paste-over"

    # turn off normal's editing keys, they ignore the selection
    for chord in (keys.split-chords (String "i a o u S-i S-a S-o S-x S-d S-c S-p C-r"))
        visual-key chord "vi.nothing"

visual-keys vi-visual-map "selection"
visual-keys vi-visual-line-map "lines"

cmd.bind! editor vi-visual-map      "v"   "vi.normal"
cmd.bind! editor vi-visual-line-map "S-v" "vi.normal"
cmd.bind! editor vi-visual-line-map "j"   "vi.line-down"
cmd.bind! editor vi-visual-line-map "k"   "vi.line-up"



#~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~#
    Caret color

    The "caret" role takes the style of one of these, by mode.
    caret-normal is the theme's own caret (also used in the minibuffer).

if ((style.role-of editor "caret-normal") < 0)
    let caret-role = (style.role-of editor "caret")
    for index in (range (countof ((editor @ 0) . themes)))
        let theme-name = (copy ((editor @ 0) . themes @ index . name))
        let theme-caret = (copy ((editor @ 0) . themes @ index . styles @ caret-role))
        style.set! editor theme-name "caret-normal" theme-caret


# jmh: lightness, colorfulness, hue
style.set! editor "dark"  "caret-insert" (style.bg (style.jmh 75.0 30.0 140.0))   # green
style.set! editor "light" "caret-insert" (style.bg (style.jmh 45.0 30.0 145.0))
style.set! editor "dark"  "caret-visual" (style.bg (style.jmh 75.0 30.0 60.0))    # orange
style.set! editor "light" "caret-visual" (style.bg (style.jmh 52.0 35.0 50.0))


fn vi-color-caret! (editor)
    let visual? = ((vi-in? editor "vi-visual") or (vi-in? editor "vi-visual-line"))
    let inserting? = ((vi-in? editor "vi-insert") and (not (vi-in? editor "vi-normal")))
    let mode-role =
        if (ui.asking? editor) "caret-normal"
        elseif visual? "caret-visual"
        elseif inserting? "caret-insert"
        else "caret-normal"

    let wanted = (style.theme-ref editor (style.role-of editor mode-role))
    let current = (style.theme-ref editor (style.role-of editor "caret"))
    let same-color? =
        and
            wanted.bg.kind == current.bg.kind
            wanted.bg.x == current.bg.x
            wanted.bg.y == current.bg.y
            wanted.bg.z == current.bg.z

    # only when it changes: setting a style makes everything drawn again
    if (not same-color?)
        style.set! editor (style.current-theme-name editor) "caret" wanted
    ;



#~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~#
    Start buffers in normal mode

    Checked before each frame, so buffers made without opening a file
    count too

hook.add! editor "before-frame"
    capture (editor) {vi-insert-map vi-normal-map}
        let new-buffer? = (not (vi-in? editor "vi-insert"))
        if (new-buffer? and (not (ui.asking? editor)))
            vi-add-layer! editor "vi-insert" vi-insert-map
            vi-add-layer! editor "vi-normal" vi-normal-map

        vi-color-caret! editor


# this file's value is nothing, so it isn't shown at startup
;
