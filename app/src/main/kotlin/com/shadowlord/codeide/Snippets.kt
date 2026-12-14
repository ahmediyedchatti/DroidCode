package com.shadowlord.codeide

/** Keywords and code templates offered while typing. */
object Snippets {
    class Snippet(val prefix: String, val description: String, val body: String)

    // In the bodies below, § marks a tab stop (§0 is where the cursor ends) and ¤ is a literal dollar sign.
    private fun s(prefix: String, description: String, body: String) =
        Snippet(prefix, description, body.replace("¤", "\\\$").replace('§', '$'))

    private fun words(text: String) = text.split(' ').filter { it.isNotEmpty() }.toTypedArray()

    private val C_FAMILY = "if else for while do switch case default break continue return true false new this static const void int char float double class public private protected try catch throw"

    private val JS = "const let var function return if else for while do switch case default break continue new this class extends super import export from async await try catch finally throw typeof instanceof delete yield true false null undefined console document window Promise Array Object String Number Boolean Math JSON Map Set setTimeout setInterval fetch require module"

    private val KEYWORDS: Map<String, String> = mapOf(
        "java" to "abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float for if implements import instanceof int interface long native new package private protected public return short static super switch synchronized this throw throws transient try var void volatile while record sealed permits yield true false null String Integer Boolean Double List ArrayList Map HashMap Set HashSet System Math Object Exception Override StringBuilder Arrays Collections Optional Stream",
        "kotlin" to "abstract actual annotation as break by catch class companion const constructor continue crossinline data do else enum expect external false final finally for fun get if import in infix init inline inner interface internal is lateinit noinline null object open operator out override package private protected public reified return sealed set super suspend tailrec this throw true try typealias val var vararg when where while String Int Long Boolean Double Float List MutableList Map MutableMap Set Array Unit Any Nothing listOf mutableListOf mapOf mutableMapOf setOf arrayOf println print require check apply also let run with takeIf lazy",
        "python" to "and as assert async await break class continue def del elif else except False finally for from global if import in is lambda None nonlocal not or pass raise return True try while with yield match case print len range enumerate zip map filter sorted sum min max abs open input int float str bool list dict set tuple type isinstance super self property staticmethod classmethod Exception ValueError TypeError KeyError",
        "javascript" to JS,
        "jsx" to "$JS useState useEffect useRef useMemo useCallback useContext className onClick onChange",
        "typescript" to "$JS interface type enum namespace implements readonly public private protected abstract declare keyof infer never unknown any void string number boolean Record Partial Required Readonly Pick Omit",
        "tsx" to "$JS interface type enum implements readonly keyof never unknown any void string number boolean useState useEffect useRef useMemo useCallback useContext className onClick onChange",
        "c" to "auto break case char const continue default do double else enum extern float for goto if inline int long register restrict return short signed sizeof static struct switch typedef union unsigned void volatile while include define ifdef ifndef endif printf scanf malloc calloc realloc free memcpy memset strlen strcmp strcpy fopen fclose fprintf NULL size_t",
        "cpp" to "$C_FAMILY auto bool constexpr decltype delete enum explicit friend inline long mutable namespace noexcept nullptr operator override short signed sizeof struct template typedef typename union unsigned using virtual volatile include define std string vector map unordered_map set pair unique_ptr shared_ptr make_unique make_shared cout cin endl size_t",
        "csharp" to "abstract as async await base bool break byte case catch char class const continue decimal default delegate do double else enum event explicit extern false finally float for foreach get if implicit in int interface internal is lock long namespace new null object operator out override params private protected public readonly record ref return sealed set short sizeof static string struct switch this throw true try typeof uint ulong using var virtual void volatile while yield Console List Dictionary Task IEnumerable Math",
        "go" to "break case chan const continue default defer else fallthrough for func go goto if import interface map package range return select struct switch type var true false nil iota string int int64 float64 bool byte rune error any append cap close copy delete len make new panic recover print println fmt Println Printf Sprintf Errorf",
        "rust" to "as async await break const continue crate dyn else enum extern false fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait true type unsafe use where while bool char str String Vec Option Some None Result Ok Err Box Rc Arc HashMap i32 i64 u8 u32 u64 usize f64 println format vec panic unwrap expect clone iter collect derive Debug Clone",
        "dart" to "abstract as assert async await break case catch class const continue covariant default deferred do dynamic else enum export extends extension external factory false final finally for get hide if implements import in interface is late library mixin new null on operator part required rethrow return set show static super switch sync this throw true try typedef var void while with yield String int double bool num List Map Set Future Stream Widget BuildContext StatelessWidget StatefulWidget State Scaffold AppBar Text Column Row Container Padding Center SizedBox Expanded ListView setState build print override",
        "swift" to "as associatedtype break case catch class continue default defer deinit do else enum extension fallthrough false fileprivate for func guard if import in init inout internal is let nil open operator private protocol public repeat rethrows return self static struct subscript super switch throw throws true try typealias var where while String Int Double Bool Array Dictionary Set Optional print",
        "php" to "abstract array as break case catch class clone const continue declare default do echo else elseif empty enum extends final finally fn for foreach function global if implements include include_once instanceof interface isset match namespace new null print private protected public readonly require require_once return static switch throw trait try unset use var while yield true false count strlen implode explode",
        "ruby" to "alias and begin break case class def defined do else elsif end ensure false for if in module next nil not or redo rescue retry return self super then true undef unless until when while yield puts print require require_relative attr_accessor attr_reader each map select reduce",
        "lua" to "and break do else elseif end false for function goto if in local nil not or repeat return then true until while print pairs ipairs tostring tonumber type table string math require setmetatable",
        "shellscript" to "if then elif else fi for while until do done case esac in function return exit echo printf read local export unset shift source cd pwd test true false grep sed awk find xargs cat mkdir chmod chown",
        "sql" to "SELECT FROM WHERE INSERT INTO VALUES UPDATE SET DELETE CREATE TABLE ALTER DROP INDEX VIEW JOIN LEFT RIGHT INNER OUTER ON GROUP BY ORDER HAVING LIMIT OFFSET UNION DISTINCT AS AND OR NOT NULL IS IN LIKE BETWEEN EXISTS CASE WHEN THEN ELSE END PRIMARY KEY FOREIGN REFERENCES UNIQUE DEFAULT INTEGER TEXT VARCHAR BOOLEAN TIMESTAMP COUNT SUM AVG MIN MAX",
        "html" to "html head body title meta link script style div span p a img ul ol li table thead tbody tr th td form input button label select option textarea header footer nav main section article aside h1 h2 h3 class id href src alt type name value placeholder rel charset content",
        "css" to "color background background-color margin padding border border-radius width height max-width min-height display flex grid block inline none position absolute relative fixed sticky top left right bottom font-family font-size font-weight text-align line-height justify-content align-items flex-direction gap overflow hidden cursor pointer transition transform opacity z-index box-shadow",
        "docker" to "FROM RUN CMD LABEL EXPOSE ENV ADD COPY ENTRYPOINT VOLUME USER WORKDIR ARG ONBUILD STOPSIGNAL HEALTHCHECK SHELL",
        "groovy" to "def class interface extends implements import package return if else for while switch case break continue new this true false null plugins dependencies repositories implementation testImplementation android defaultConfig buildTypes",
        "nix" to "let in with rec inherit import if then else assert or true false null pkgs lib mkShell mkDerivation buildInputs nativeBuildInputs shellHook stdenv fetchurl fetchFromGitHub",
    )

    private val ALIASES = mapOf("scss" to "css", "vue" to "html", "svelte" to "html")

    fun keywords(lang: String): Array<String> = words(KEYWORDS[ALIASES[lang] ?: lang].orEmpty())

    private val BRACE_LOOPS = listOf(
        s("if", "if block", "if (§1) {\n    §0\n}"),
        s("ife", "if / else", "if (§1) {\n    §2\n} else {\n    §0\n}"),
        s("fori", "counting loop", "for (int §{1:i} = 0; §1 < §{2:n}; §1++) {\n    §0\n}"),
        s("while", "while loop", "while (§1) {\n    §0\n}"),
        s("switch", "switch", "switch (§1) {\n    case §2:\n        §0\n        break;\n    default:\n        break;\n}"),
    )

    private val JS_SNIPPETS = listOf(
        s("log", "console.log", "console.log(§1);§0"),
        s("fn", "function", "function §{1:name}(§2) {\n    §0\n}"),
        s("afn", "arrow function", "const §{1:name} = (§2) => {\n    §0\n};"),
        s("asyncfn", "async function", "async function §{1:name}(§2) {\n    §0\n}"),
        s("if", "if block", "if (§1) {\n    §0\n}"),
        s("fori", "counting loop", "for (let §{1:i} = 0; §1 < §{2:n}; §1++) {\n    §0\n}"),
        s("forof", "for ... of", "for (const §{1:item} of §{2:items}) {\n    §0\n}"),
        s("try", "try / catch", "try {\n    §1\n} catch (§{2:error}) {\n    §0\n}"),
        s("class", "class", "class §{1:Name} {\n    constructor(§2) {\n        §0\n    }\n}"),
        s("imp", "import", "import §{2:name} from '§{1:module}';§0"),
    )

    private val REACT = JS_SNIPPETS + listOf(
        s("rfc", "React component", "export default function §{1:Component}() {\n    return (\n        <div>\n            §0\n        </div>\n    );\n}"),
        s("useState", "state hook", "const [§{1:value}, §{2:setValue}] = useState(§0);"),
        s("useEffect", "effect hook", "useEffect(() => {\n    §0\n}, [§1]);"),
    )

    private val PAGE = listOf(
        s("html5", "HTML page", "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n    <meta charset=\"utf-8\">\n    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n    <title>§{1:Page}</title>\n</head>\n<body>\n    §0\n</body>\n</html>"),
        s("div", "div", "<div class=\"§1\">\n    §0\n</div>"),
        s("a", "link", "<a href=\"§1\">§0</a>"),
        s("img", "image", "<img src=\"§1\" alt=\"§2\">§0"),
        s("link", "stylesheet", "<link rel=\"stylesheet\" href=\"§{1:style.css}\">§0"),
        s("script", "script file", "<script src=\"§1\"></script>§0"),
        s("ul", "list", "<ul>\n    <li>§0</li>\n</ul>"),
    )

    private val SNIPPETS: Map<String, List<Snippet>> = mapOf(
        "java" to BRACE_LOOPS + listOf(
            s("main", "main method", "public static void main(String[] args) {\n    §0\n}"),
            s("sout", "print line", "System.out.println(§1);§0"),
            s("class", "class", "public class §{1:Name} {\n    §0\n}"),
            s("fore", "for each", "for (§{1:var} §{2:item} : §{3:items}) {\n    §0\n}"),
            s("try", "try / catch", "try {\n    §1\n} catch (§{2:Exception} e) {\n    §0\n}"),
        ),
        "kotlin" to listOf(
            s("main", "main function", "fun main() {\n    §0\n}"),
            s("fun", "function", "fun §{1:name}(§2) {\n    §0\n}"),
            s("class", "class", "class §{1:Name} {\n    §0\n}"),
            s("data", "data class", "data class §{1:Name}(val §{2:value}: §{3:String})§0"),
            s("if", "if block", "if (§1) {\n    §0\n}"),
            s("for", "for loop", "for (§{1:item} in §{2:items}) {\n    §0\n}"),
            s("when", "when", "when (§1) {\n    §2 -> §3\n    else -> §0\n}"),
            s("println", "print line", "println(§1)§0"),
        ),
        "python" to listOf(
            s("def", "function", "def §{1:name}(§2):\n    §0"),
            s("class", "class", "class §{1:Name}:\n    def __init__(self§2):\n        §0"),
            s("ifmain", "script entry point", "if __name__ == \"__main__\":\n    §0"),
            s("if", "if block", "if §1:\n    §0"),
            s("for", "for loop", "for §{1:item} in §{2:items}:\n    §0"),
            s("while", "while loop", "while §1:\n    §0"),
            s("try", "try / except", "try:\n    §1\nexcept §{2:Exception} as e:\n    §0"),
            s("with", "open a file", "with open(§{1:path}) as §{2:f}:\n    §0"),
        ),
        "javascript" to JS_SNIPPETS,
        "typescript" to JS_SNIPPETS + s("interface", "interface", "interface §{1:Name} {\n    §0\n}"),
        "jsx" to REACT,
        "tsx" to REACT + s("interface", "interface", "interface §{1:Props} {\n    §0\n}"),
        "c" to BRACE_LOOPS + listOf(
            s("main", "main function", "int main(void) {\n    §0\n    return 0;\n}"),
            s("inc", "include", "#include <§{1:stdio.h}>§0"),
            s("printf", "printf", "printf(\"§1\");§0"),
            s("struct", "struct", "typedef struct {\n    §0\n} §{1:Name};"),
        ),
        "cpp" to BRACE_LOOPS + listOf(
            s("main", "main function", "int main() {\n    §0\n    return 0;\n}"),
            s("inc", "include", "#include <§{1:iostream}>§0"),
            s("cout", "print line", "std::cout << §1 << std::endl;§0"),
            s("class", "class", "class §{1:Name} {\npublic:\n    §0\n};"),
        ),
        "csharp" to BRACE_LOOPS + listOf(
            s("main", "Main method", "static void Main(string[] args)\n{\n    §0\n}"),
            s("cw", "print line", "Console.WriteLine(§1);§0"),
            s("class", "class", "public class §{1:Name}\n{\n    §0\n}"),
            s("foreach", "for each", "foreach (var §{1:item} in §{2:items})\n{\n    §0\n}"),
            s("prop", "property", "public §{1:string} §{2:Name} { get; set; }§0"),
        ),
        "go" to listOf(
            s("main", "main package", "package main\n\nimport \"fmt\"\n\nfunc main() {\n\t§0\n}"),
            s("func", "function", "func §{1:name}(§2) {\n\t§0\n}"),
            s("if", "if block", "if §1 {\n\t§0\n}"),
            s("iferr", "error check", "if err != nil {\n\t§{1:return err}\n}§0"),
            s("for", "counting loop", "for §{1:i} := 0; §1 < §{2:n}; §1++ {\n\t§0\n}"),
            s("struct", "struct", "type §{1:Name} struct {\n\t§0\n}"),
            s("pl", "print line", "fmt.Println(§1)§0"),
        ),
        "rust" to listOf(
            s("main", "main function", "fn main() {\n    §0\n}"),
            s("fn", "function", "fn §{1:name}(§2) {\n    §0\n}"),
            s("pl", "print line", "println!(\"{}\", §1);§0"),
            s("struct", "struct", "struct §{1:Name} {\n    §0\n}"),
            s("impl", "impl block", "impl §{1:Name} {\n    §0\n}"),
            s("match", "match", "match §1 {\n    §2 => §3,\n    _ => §0,\n}"),
            s("for", "for loop", "for §{1:item} in §{2:items} {\n    §0\n}"),
        ),
        "dart" to BRACE_LOOPS + listOf(
            s("main", "main function", "void main() {\n  §0\n}"),
            s("stless", "stateless widget", "class §{1:Name} extends StatelessWidget {\n  const §1({super.key});\n\n  @override\n  Widget build(BuildContext context) {\n    return §0;\n  }\n}"),
            s("stful", "stateful widget", "class §{1:Name} extends StatefulWidget {\n  const §1({super.key});\n\n  @override\n  State<§1> createState() => _§1State();\n}\n\nclass _§1State extends State<§1> {\n  @override\n  Widget build(BuildContext context) {\n    return §0;\n  }\n}"),
        ),
        "swift" to listOf(
            s("func", "function", "func §{1:name}(§2) {\n    §0\n}"),
            s("struct", "struct", "struct §{1:Name} {\n    §0\n}"),
            s("guard", "guard", "guard §1 else {\n    §0\n}"),
        ),
        "php" to BRACE_LOOPS + listOf(
            s("php", "PHP tag", "<?php\n§0"),
            s("function", "function", "function §{1:name}(§2) {\n    §0\n}"),
            s("foreach", "for each", "foreach (¤§{1:items} as ¤§{2:item}) {\n    §0\n}"),
        ),
        "ruby" to listOf(
            s("def", "method", "def §{1:name}\n  §0\nend"),
            s("class", "class", "class §{1:Name}\n  §0\nend"),
            s("each", "each block", "§{1:items}.each do |§{2:item}|\n  §0\nend"),
        ),
        "lua" to listOf(
            s("function", "function", "function §{1:name}(§2)\n  §0\nend"),
            s("if", "if block", "if §1 then\n  §0\nend"),
            s("for", "for loop", "for §{1:i} = 1, §{2:n} do\n  §0\nend"),
        ),
        "shellscript" to listOf(
            s("shebang", "bash header", "#!/usr/bin/env bash\nset -euo pipefail\n\n§0"),
            s("if", "if block", "if [[ §1 ]]; then\n    §0\nfi"),
            s("for", "for loop", "for §{1:item} in §{2:list}; do\n    §0\ndone"),
            s("func", "function", "§{1:name}() {\n    §0\n}"),
        ),
        "sql" to listOf(
            s("select", "query", "SELECT §{1:*} FROM §{2:table} WHERE §0;"),
            s("insert", "insert a row", "INSERT INTO §{1:table} (§2) VALUES (§0);"),
            s("create", "new table", "CREATE TABLE §{1:name} (\n    id INTEGER PRIMARY KEY,\n    §0\n);"),
        ),
        "html" to PAGE,
        "vue" to PAGE + s("vbase", "Vue component", "<script setup lang=\"ts\">\n§0\n</script>\n\n<template>\n    <div></div>\n</template>\n\n<style scoped>\n</style>"),
        "svelte" to PAGE,
        "docker" to listOf(
            s("FROM", "base setup", "FROM §{1:ubuntu:24.04}\nWORKDIR /app\nCOPY . .\nRUN §2\nCMD [\"§0\"]"),
        ),
    )

    fun of(lang: String): List<Snippet> = SNIPPETS[lang].orEmpty()
}
