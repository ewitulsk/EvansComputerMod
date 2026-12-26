use super::*;

const LAMP: &str = r#"
class = "Lamp"
types = ["lamp", "big_lamp"]
requires = ["setBrightness"]
doc = "A lamp."

[[method]]
name = "setBrightness"
args = ["level: int", "fade: float?"]
doc = 'Quotes """ and \ are kept.'

[[method]]
name = "getColour"
returns = ["float", "float", "float?"]

[[method]]
name = "end"
args = ["type: str"]
returns = "bool"

[[method]]
name = "run"
args = ["program: str", "args: any*"]
returns = "any"

[[event]]
name = "lamp_broken"
as = "wait_broken"

[[event]]
name = "lamp_level"
as = "wait_level"
args = ["level: int"]
"#;

#[test]
fn snake_case_names() {
    for (name, want) in [
        ("setTextScale", "set_text_scale"),
        ("getDiskID", "get_disk_id"),
        ("isColour", "is_colour"),
        ("HTTPGet", "http_get"),
        ("already_snake", "already_snake"),
        ("write", "write"),
    ] {
        assert_eq!(snake_case(name), want);
    }
}

#[test]
fn python_has_hints_defaults_and_escaped_docs() {
    let py = python(&Definition::parse(LAMP).unwrap());
    for line in [
        "class Lamp(peripheral.Typed):",
        "    TYPES = (\"lamp\", \"big_lamp\",)",
        "    def set_brightness(self, level: int, fade: \"float | None\" = None) -> None:",
        "        self._invoke(\"setBrightness\", 1, (level, fade,))",
        "    def get_colour(self) -> tuple:",
        "        return self._invoke(\"getColour\", 0, ())",
        "    def end_(self, type_: str) -> bool:",
        "    def run(self, program: str, *args) -> object:",
        "        return self._invoke(\"run\", 1 + len(args), (program, *args,))",
        "        return self._wait(\"lamp_broken\", timeout) is not None",
    ] {
        assert!(py.lines().any(|l| l == line), "missing {line:?} in\n{py}");
    }
    assert!(py.contains(r#"Quotes \"\"\" and \\ are kept."#), "{py}");
}

#[test]
fn lua_and_rust_have_the_same_methods() {
    let d = Definition::parse(LAMP).unwrap();
    let (l, r) = (lua(&d), rust(&d));
    for name in ["set_brightness", "get_colour", "end_", "run", "wait_broken", "wait_level"] {
        assert!(l.contains(&format!("function Lamp:{name}(")), "{name} in\n{l}");
        assert!(r.contains(&format!("pub fn {name}(&self")), "{name} in\n{r}");
    }
    assert!(l.contains("self:_invoke(\"run\", 1 + select(\"#\", ...), program, ...)"), "{l}");
    assert!(r.contains("pub fn set_brightness(&self, level: i64, fade: Option<f64>) -> Result<()>"), "{r}");
    assert!(r.contains("-> Result<(f64, f64, Option<f64>)>"), "{r}");
    assert!(r.contains("-> Result<Option<i64>>"), "{r}");
}

#[test]
fn mistakes_are_explained() {
    let with = |methods: &str| Definition::parse(&format!("class = \"A\"\ntypes = [\"a\"]\n{methods}")).unwrap_err();
    for (text, want) in [
        ("[[method]]\nname = \"a\"\nargs = [\"x: number\"]", "unknown type 'number'"),
        ("[[method]]\nname = \"a\"\nargs = [\"x\"]", "is not \"name: type\""),
        ("[[method]]\nname = \"a\"\nargs = [\"x: int?\", \"y: int\"]", "can't follow an optional"),
        ("[[method]]\nname = \"a\"\nargs = [\"x: any*\", \"y: int\"]", "must be the last"),
        ("[[method]]\nname = \"getA\"\n[[method]]\nname = \"get_a\"", "already a 'get_a'"),
        ("[[method]]\nname = \"a b\"", "can't be a method name"),
        ("[[method]]\nname = \"a\"\nreturn = \"int\"", "unknown field"),
    ] {
        let e = with(text);
        assert!(e.contains(want), "{text}: {e}");
    }
    assert!(Definition::parse("class = \"A\"\ntypes = []").unwrap_err().contains("at least one"));
}

#[test]
fn a_draft_is_a_valid_definition() {
    let method = |name: &str, params: &[(&str, &str, bool)], returns: &str| Described {
        name: name.into(),
        doc: "say \"hi\"".into(),
        params: params.iter().map(|(n, t, o)| (n.to_string(), t.to_string(), *o)).collect(),
        returns: returns.into(),
    };
    let text = draft(
        &["minecraft:brewing_stand".into(), "inventory".into()],
        &[
            method("setTextScale", &[("arg1", "float", false)], ""),
            method("getSize", &[], "any"),
            method("list", &[("arg1", "dict", true)], "dict"),
            method("callRemote", &[("args", "any", true)], "any"),
        ],
    );
    let d = Definition::parse(&text).unwrap_or_else(|e| panic!("{e}\n{text}"));
    assert_eq!((d.class.as_str(), d.types.as_slice()), ("BrewingStand", &["minecraft:brewing_stand".to_string()][..]));
    assert_eq!(d.methods.len(), 4);
    assert!(d.methods[3].args[0].rest);
    assert_eq!(d.methods[2].args[0].ty, Type { kind: Kind::Map, optional: true });
}

/// The committed `cc` library is what its definitions give now.
#[test]
fn the_cc_library_is_up_to_date() {
    for (path, text) in cc::files() {
        let on_disk = std::fs::read_to_string(&path).unwrap_or_default().replace("\r\n", "\n");
        assert!(on_disk == text, "{} is out of date: cargo run -p ecm-periphgen --example cc", path.display());
    }
}
