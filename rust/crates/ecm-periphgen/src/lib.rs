//! Typed peripheral APIs from a definition file (docs/PERIPHERAL_APIS.md): one
//! TOML file per kind of peripheral becomes a Rust module, a Python module and
//! a Lua module with the same methods. Used by the `periphgen` program and to
//! write the bundled `cc` library (`cargo run -p ecm-periphgen --example cc`).

#[doc(hidden)]
pub mod cc;
mod emit;

pub use emit::{lua, python, rust};

use serde::Deserialize;

/// A definition file.
#[derive(Clone, Debug, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Definition {
    /// The class: `Monitor`.
    pub class: String,
    /// Peripheral types it is for; one of them is enough.
    pub types: Vec<String>,
    /// Methods a peripheral must have to be one, besides its type.
    #[serde(default)]
    pub requires: Vec<String>,
    #[serde(default)]
    pub doc: String,
    #[serde(default, rename = "method")]
    pub methods: Vec<Method>,
    #[serde(default, rename = "event")]
    pub events: Vec<Event>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Method {
    /// The peripheral's own name for it: `setTextScale`.
    pub name: String,
    /// The name in the API, if not `name` in snake_case.
    #[serde(rename = "as")]
    pub rename: Option<String>,
    /// `"scale: float"`, `"label: str?"` (optional), `"args: any*"` (any number, last).
    #[serde(default)]
    pub args: Vec<Arg>,
    /// `"float"`, `"str?"`, or a list of them for several results.
    #[serde(default)]
    pub returns: Returns,
    #[serde(default)]
    pub doc: String,
}

/// An event that starts with the attachment name; the API waits for the
/// device's own.
#[derive(Clone, Debug, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Event {
    /// `monitor_touch`.
    pub name: String,
    /// The API's method: `wait_touch`.
    #[serde(rename = "as")]
    pub method: String,
    /// What follows the attachment name.
    #[serde(default)]
    pub args: Vec<Arg>,
    #[serde(default)]
    pub doc: String,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Kind {
    Int,
    Float,
    Bool,
    Str,
    Bytes,
    List,
    Map,
    Any,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize)]
#[serde(try_from = "String")]
pub struct Type {
    pub kind: Kind,
    pub optional: bool,
}

impl TryFrom<String> for Type {
    type Error = String;

    fn try_from(text: String) -> Result<Self, String> {
        let text = text.trim();
        let (name, optional) = match text.strip_suffix('?') {
            Some(name) => (name, true),
            None => (text, false),
        };
        let kind = match name {
            "int" => Kind::Int,
            "float" => Kind::Float,
            "bool" => Kind::Bool,
            "str" => Kind::Str,
            "bytes" => Kind::Bytes,
            "list" => Kind::List,
            "map" => Kind::Map,
            "any" => Kind::Any,
            _ => return Err(format!("unknown type '{name}' (use int, float, bool, str, bytes, list, map or any)")),
        };
        Ok(Type { kind, optional })
    }
}

#[derive(Clone, Debug, PartialEq, Eq, Deserialize)]
#[serde(try_from = "String")]
pub struct Arg {
    pub name: String,
    pub ty: Type,
    /// Any number of these.
    pub rest: bool,
}

impl TryFrom<String> for Arg {
    type Error = String;

    fn try_from(text: String) -> Result<Self, String> {
        let (name, ty) = text.split_once(':').ok_or_else(|| format!("'{text}' is not \"name: type\""))?;
        let name = name.trim();
        if !is_identifier(name) {
            return Err(format!("'{name}' can't be an argument's name"));
        }
        let (ty, rest) = match ty.trim().strip_suffix('*') {
            Some("any") => ("any", true),
            Some(_) => return Err(format!("'{text}': only any* takes any number of values")),
            None => (ty, false),
        };
        Ok(Arg { name: name.to_string(), ty: Type::try_from(ty.to_string())?, rest })
    }
}

/// Nothing, one value or several.
#[derive(Clone, Debug, Default, Deserialize)]
#[serde(from = "OneOrMany")]
pub struct Returns(pub Vec<Type>);

#[derive(Deserialize)]
#[serde(untagged)]
enum OneOrMany {
    One(Type),
    Many(Vec<Type>),
}

impl From<OneOrMany> for Returns {
    fn from(r: OneOrMany) -> Self {
        Returns(match r {
            OneOrMany::One(t) => vec![t],
            OneOrMany::Many(all) => all,
        })
    }
}

/// Words one of the three languages keeps for itself, and what every typed
/// API has already: a name that is one gets a `_` at the end, in all three.
const TAKEN: &[&str] = &[
    "and", "as", "assert", "async", "await", "break", "class", "const", "continue", "crate", "def", "del", "do", "dyn", "elif",
    "else", "elseif", "end", "enum", "except", "extern", "false", "finally", "fn", "for", "from", "function", "global", "goto",
    "if", "impl", "import", "in", "is", "lambda", "let", "local", "loop", "match", "mod", "move", "mut", "nil", "nonlocal",
    "not", "or", "pass", "pub", "raise", "ref", "repeat", "return", "self", "static", "struct", "super", "then", "trait",
    "true", "try", "type", "unsafe", "until", "use", "where", "while", "with", "yield", // languages
    "name", "types", "methods", "call", "find", "find_all", "wrap", "device", // the API's own
];

fn is_identifier(name: &str) -> bool {
    !name.is_empty() && !name.starts_with(|c: char| c.is_ascii_digit()) && name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_')
}

fn free(name: String) -> String {
    if TAKEN.contains(&name.as_str()) { name + "_" } else { name }
}

/// `setTextScale` as `set_text_scale`, `getDiskID` as `get_disk_id`.
pub fn snake_case(name: &str) -> String {
    let chars: Vec<char> = name.chars().collect();
    let mut out = String::new();
    for (i, &c) in chars.iter().enumerate() {
        let starts_word = c.is_ascii_uppercase()
            && i > 0
            && chars[i - 1] != '_'
            && (!chars[i - 1].is_ascii_uppercase() || chars.get(i + 1).is_some_and(|n| n.is_ascii_lowercase()));
        if starts_word {
            out.push('_');
        }
        out.push(c.to_ascii_lowercase());
    }
    out
}

impl Arg {
    /// Its name in the generated code.
    pub fn ident(&self) -> String {
        if self.name == "name" { self.name.clone() } else { free(self.name.clone()) }
    }
}

impl Method {
    /// Its name in the generated code.
    pub fn ident(&self) -> String {
        free(self.rename.clone().unwrap_or_else(|| snake_case(&self.name)))
    }

    /// How many arguments must be given.
    pub fn required(&self) -> usize {
        self.args.iter().filter(|a| !a.ty.optional && !a.rest).count()
    }
}

impl Definition {
    /// Read a definition file.
    pub fn parse(text: &str) -> Result<Definition, String> {
        let d: Definition = toml::from_str(text).map_err(|e| e.to_string())?;
        d.check()?;
        Ok(d)
    }

    fn check(&self) -> Result<(), String> {
        if !is_identifier(&self.class) {
            return Err(format!("class: '{}' can't be a class name", self.class));
        }
        if self.types.is_empty() {
            return Err("types: give at least one peripheral type".to_string());
        }
        let mut names = std::collections::BTreeSet::new();
        for m in &self.methods {
            let name = m.ident();
            if !is_identifier(&name) {
                return Err(format!("method {}: '{name}' can't be a method name; give one with as = \"...\"", m.name));
            }
            if !names.insert(name.clone()) {
                return Err(format!("method {}: there is already a '{name}'; give another name with as = \"...\"", m.name));
            }
            check_args(&m.name, &m.args)?;
        }
        for e in &self.events {
            if !is_identifier(&e.method) || !names.insert(free(e.method.clone())) {
                return Err(format!("event {}: as = '{}' is taken or can't be a method name", e.name, e.method));
            }
            if e.args.iter().any(|a| a.rest) {
                return Err(format!("event {}: any* is for methods", e.name));
            }
        }
        Ok(())
    }
}

fn check_args(method: &str, args: &[Arg]) -> Result<(), String> {
    let mut optional = false;
    let mut names = std::collections::BTreeSet::new();
    for (i, a) in args.iter().enumerate() {
        if !names.insert(a.ident()) {
            return Err(format!("method {method}: two arguments are called '{}'", a.name));
        }
        if a.rest && i + 1 != args.len() {
            return Err(format!("method {method}: '{}' (any*) must be the last argument", a.name));
        }
        if optional && !a.ty.optional && !a.rest {
            return Err(format!("method {method}: '{}' must be given, so it can't follow an optional argument", a.name));
        }
        optional |= a.ty.optional;
    }
    Ok(())
}

/// A method as an attached peripheral describes it, for [`draft`].
pub struct Described {
    pub name: String,
    pub doc: String,
    /// (name, type, optional)
    pub params: Vec<(String, String, bool)>,
    pub returns: String,
}

/// A definition to start from, for an attached peripheral: every method, with
/// what the peripheral says about it.
pub fn draft(types: &[String], methods: &[Described]) -> String {
    let main = types.first().map(String::as_str).unwrap_or("peripheral");
    let quoted = |s: &str| toml::Value::String(s.to_string()).to_string();
    let ty = |t: &str| match t {
        "dict" => "map".to_string(),
        "int" | "float" | "bool" | "str" | "bytes" | "list" => t.to_string(),
        _ => "any".to_string(),
    };
    let class: String = main
        .rsplit(':')
        .next()
        .unwrap_or(main)
        .split(|c: char| !c.is_ascii_alphanumeric())
        .filter(|w| !w.is_empty())
        .map(|w| w[..1].to_ascii_uppercase() + &w[1..])
        .collect();
    let class = if is_identifier(&class) { class } else { "Device".to_string() };
    let mut out = format!(
        "# Drafted from an attached '{main}'. Give the arguments real names, correct the\n\
         # types marked any, and delete what you don't need. Then: periphgen python FILE\n\n\
         class = \"{class}\"\ntypes = [{}]\n\
         # Methods it must have to be a {class}, besides its type:\nrequires = []\ndoc = \"\"\n",
        quoted(main)
    );
    for m in methods {
        // No types known: the peripheral reads its arguments itself.
        let args: Vec<String> = m
            .params
            .iter()
            .map(|(name, t, optional)| match (name.as_str(), ty(t).as_str()) {
                ("args", "any") => quoted("args: any*"),
                (name, t) => quoted(&format!("{name}: {t}{}", if *optional { "?" } else { "" })),
            })
            .collect();
        out.push_str(&format!("\n[[method]]\nname = {}\n", quoted(&m.name)));
        if !args.is_empty() {
            out.push_str(&format!("args = [{}]\n", args.join(", ")));
        }
        if !m.returns.is_empty() {
            out.push_str(&format!("returns = {}\n", quoted(&ty(&m.returns))));
        }
        if !m.doc.is_empty() {
            out.push_str(&format!("doc = {}\n", quoted(&m.doc)));
        }
    }
    out
}

#[cfg(test)]
mod tests;
