{
  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    tree-sitter-bend2 = {
      url = "github:nicolas-abril/tree-sitter-bend2";
      flake = false;
    };
  };

  outputs = { self, nixpkgs, tree-sitter-bend2 }:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs { inherit system; };

      mkGrammar = name: src: pkgs.stdenv.mkDerivation {
        pname = "ts-grammar-${name}";
        version = "unstable";
        inherit src;
        buildPhase = ''
          runHook preBuild
          srcs="src/parser.c"
          if [ -f src/scanner.c ]; then
            srcs="$srcs src/scanner.c"
          fi
          $CC -O2 -shared -fPIC -I src $srcs -o ${name}.so
          runHook postBuild
        '';
        installPhase = ''
          runHook preInstall
          mkdir -p $out
          cp ${name}.so $out/
          cp queries/highlights.scm $out/${name}.scm
          runHook postInstall
        '';
      };
    in {
      packages.${system}.grammars = pkgs.symlinkJoin {
        name = "shenanigan-grammars";
        paths = [
          (mkGrammar "bend2" tree-sitter-bend2)
        ];
      };
    };
}
