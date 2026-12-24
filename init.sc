style.set-font-size! editor 15.0
style.font-size editor
style.set-margin! editor 12.0
style.set-font! editor "PragmataPro Mono Liga"


cmd.define! editor "ruler"
    "Draw vertical ruler in given column number"
    fn (e)
        let n ok? =
            ui.ask-number e "Ruler at column"

        if ok?
            let b = ((e @ 0) . live)
            
            if (n < 0)
                setting.unset! e b "ruler"
            else
                # shenanigan also starts the column number with 0 like emacs
                  so we compensate by adding 1
                setting.set! e b "ruler" (ui.digits (n + 1))
        ;

lang.define-grammar! editor "/home/manueljlin/.config/shenanigan/grammars" "bend2" "Bend2" "*.bend" "#"


load-file "simple-vi.sc"
