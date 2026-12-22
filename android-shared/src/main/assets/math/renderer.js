window.MathJax = {
    startup: {
        typeset: false,
        ready() {
            MathJax.startup.defaultReady();
            MathJax.startup.promise.then(() => {
                document.title = "Gravbit formula renderer ready";
            });
        }
    },
    tex: {
        packages: [
            "base", "ams", "amscd", "boldsymbol", "braket", "cancel", "cases",
            "centernot", "color", "extpfeil", "gensymb", "mathtools", "mhchem", "newcommand",
            "textcomp", "textmacros", "unicode", "upgreek", "verb"
        ],
        maxBuffer: 24576,
        maxMacros: 1000,
        formatError(_jax, error) {
            throw error;
        }
    },
    svg: {fontCache: "none"}
};

const serializer = new XMLSerializer();

window.renderFormulaBatch = function (formulas) {
    return formulas.map(({tex, display}) => {
        try {
            // Macros, environments, colors and equation labels belong to one formula.
            const options = Object.assign({}, MathJax.config.options, {
                InputJax: MathJax.startup.getInputJax(),
                OutputJax: MathJax.startup.output
            });
            const formulaDocument = MathJax._.mathjax.mathjax.document(document, options);
            const svg = formulaDocument.convert(tex, {display}).querySelector("svg");
            // Android tints the glyph layer for each theme. Keep box fills translucent.
            const fills = svg.querySelectorAll('rect[data-bgcolor="true"]');
            for (let i = 0; i < fills.length; i++) {
                fills[i].setAttribute("fill-opacity", "0.16");
            }
            const heightEx = Number.parseFloat(svg.getAttribute("height"));
            const source = serializer.serializeToString(svg);
            return source.length <= 524288 ? {source, heightEx} : null;
        } catch (_error) {
            return null;
        }
    });
};
