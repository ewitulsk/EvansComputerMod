//! Source code from a [`Definition`], one function per language.

use crate::{free, Arg, Definition, Kind, Method, Type};
use std::fmt::Write;

const NOTICE: &str = "Written by periphgen from a definition file; change that and run periphgen again.";

/// Text broken into lines of at most `width` characters, keeping its own line breaks.
fn wrapped(text: &str, width: usize) -> Vec<String> {
    let mut out = Vec::new();
    for paragraph in text.trim().lines() {
        let mut line = String::new();
        for word in paragraph.split_whitespace() {
            if !line.is_empty() && line.len() + 1 + word.len() > width {
                out.push(std::mem::take(&mut line));
            }
            if !line.is_empty() {
                line.push(' ');
            }
            line.push_str(word);
        }
        out.push(line);
    }
    out
}

fn comment(out: &mut String, prefix: &str, text: &str) {
    if text.trim().is_empty() {
        return;
    }
    for line in wrapped(text, 96 - prefix.len()) {
        let _ = writeln!(out, "{}", format!("{prefix}{line}").trim_end());
    }
}

fn quoted_list(items: &[String]) -> String {
    items.iter().map(|s| format!("{s:?}")).collect::<Vec<_>>().join(", ")
}

// ------------------------------------------------------------------ Python

fn python_type(t: Type) -> &'static str {
    match (t.kind, t.optional) {
        (Kind::Int, false) => "int",
        (Kind::Float, false) => "float",
        (Kind::Bool, false) => "bool",
        (Kind::Str, false) => "str",
        (Kind::Bytes, false) => "bytes",
        (Kind::List, false) => "list",
        (Kind::Map, false) => "dict",
        (Kind::Int, true) => "\"int | None\"",
        (Kind::Float, true) => "\"float | None\"",
        (Kind::Bool, true) => "\"bool | None\"",
        (Kind::Str, true) => "\"str | None\"",
        (Kind::Bytes, true) => "\"bytes | None\"",
        (Kind::List, true) => "\"list | None\"",
        (Kind::Map, true) => "\"dict | None\"",
        (Kind::Any, _) => "object",
    }
}

fn docstring(out: &mut String, indent: &str, text: &str) {
    let text = text.replace('\\', "\\\\").replace("\"\"\"", "\\\"\\\"\\\"");
    let lines = wrapped(&text, 92 - indent.len());
    if text.trim().is_empty() || lines.is_empty() {
        return;
    }
    let last = lines.len() - 1;
    for (i, line) in lines.iter().enumerate() {
        let open = if i == 0 { "\"\"\"" } else { "" };
        let close = if i == last { "\"\"\"" } else { "" };
        let _ = writeln!(out, "{}", format!("{indent}{open}{line}{close}").trim_end());
    }
}

/// A Python module with one class over `peripheral.Typed`.
pub fn python(d: &Definition) -> String {
    let mut out = String::new();
    let doc = if d.doc.trim().is_empty() { format!("{}.", d.class) } else { d.doc.clone() };
    docstring(&mut out, "", &doc);
    let _ = write!(out, "# {NOTICE}\n\nimport peripheral\n\n\nclass {}(peripheral.Typed):\n", d.class);
    let tuple = |items: &[String]| if items.is_empty() { "()".to_string() } else { format!("({},)", quoted_list(items)) };
    let _ = writeln!(out, "    TYPES = {}\n    REQUIRES = {}", tuple(&d.types), tuple(&d.requires));
    for m in &d.methods {
        let mut params = String::from("self");
        let mut values = String::new();
        let mut required = m.required().to_string();
        for a in &m.args {
            let name = a.ident();
            if a.rest {
                let _ = write!(params, ", *{name}");
                let _ = write!(values, "*{name}, ");
                required = format!("{} + len({name})", m.args.len() - 1);
            } else {
                let default = if a.ty.optional { " = None" } else { "" };
                let _ = write!(params, ", {name}: {}{default}", python_type(a.ty));
                let _ = write!(values, "{name}, ");
            }
        }
        let returns = match m.returns.0.as_slice() {
            [] => "None",
            [one] => python_type(*one),
            _ => "tuple",
        };
        let _ = writeln!(out, "\n    def {}({params}) -> {returns}:", m.ident());
        docstring(&mut out, "        ", &m.doc);
        let values = if values.is_empty() { "()".to_string() } else { format!("({})", values.trim_end_matches(' ')) };
        let call = format!("self._invoke({:?}, {required}, {values})", m.name);
        let _ = match m.returns.0.as_slice() {
            [] => writeln!(out, "        {call}"),
            _ => writeln!(out, "        return {call}"),
        };
    }
    for e in &d.events {
        let returns = match e.args.as_slice() {
            [] => "bool",
            [one] => python_type(Type { optional: true, ..one.ty }),
            _ => "\"tuple | None\"",
        };
        let _ = writeln!(out, "\n    def {}(self, timeout: \"float | None\" = None) -> {returns}:", free(e.method.clone()));
        docstring(&mut out, "        ", &event_doc(&e.doc, &e.args, "None", "False"));
        let wait = format!("self._wait({:?}, timeout)", e.name);
        let _ = match e.args.len() {
            0 => writeln!(out, "        return {wait} is not None"),
            1 => writeln!(out, "        got = {wait}\n        return None if got is None else got[0]"),
            _ => writeln!(out, "        return {wait}"),
        };
    }
    out
}

fn event_doc(doc: &str, args: &[Arg], nothing: &str, no: &str) -> String {
    let names: Vec<&str> = args.iter().map(|a| a.name.as_str()).collect();
    let what = match names.as_slice() {
        [] => format!("Whether it came within `timeout` seconds ({no} if not)."),
        _ => format!("Returns {}, or {nothing} after `timeout` seconds.", names.join(", ")),
    };
    format!("{} {what} Other events are dropped while waiting.", doc.trim()).trim().to_string()
}

// ------------------------------------------------------------------ Lua

/// A Lua module that returns one class made with `peripheral.Typed`.
pub fn lua(d: &Definition) -> String {
    let mut out = String::new();
    let doc = if d.doc.trim().is_empty() { format!("{}.", d.class) } else { d.doc.clone() };
    comment(&mut out, "-- ", &doc);
    let class = &d.class;
    let _ = write!(
        out,
        "-- {NOTICE}\n\nlocal peripheral = require(\"peripheral\")\n\nlocal {class} = peripheral.Typed({class:?}, {{{}}}, {{{}}})\n",
        quoted_list(&d.types),
        quoted_list(&d.requires)
    );
    for m in &d.methods {
        let names: Vec<String> = m.args.iter().map(|a| if a.rest { "...".to_string() } else { a.ident() }).collect();
        out.push('\n');
        comment(&mut out, "--- ", &m.doc);
        let signature = lua_signature(m);
        if !signature.is_empty() {
            let _ = writeln!(out, "--- {signature}");
        }
        let _ = writeln!(out, "function {class}:{}({})", m.ident(), names.join(", "));
        let required = if m.args.last().is_some_and(|a| a.rest) {
            format!("{} + select(\"#\", ...)", m.args.len() - 1)
        } else {
            m.required().to_string()
        };
        let args = names.iter().map(|n| format!(", {n}")).collect::<String>();
        let back = if m.returns.0.is_empty() { "" } else { "return " };
        let _ = writeln!(out, "  {back}self:_invoke({:?}, {required}{args})\nend", m.name);
    }
    for e in &d.events {
        out.push('\n');
        comment(&mut out, "--- ", &event_doc(&e.doc, &e.args, "nil", "false"));
        let _ = writeln!(out, "function {class}:{}(timeout)", free(e.method.clone()));
        if e.args.is_empty() {
            let _ = writeln!(out, "  return (self:_wait({:?}, timeout)) ~= nil\nend", e.name);
        } else {
            let names = e.args.iter().map(Arg::ident).collect::<Vec<_>>().join(", ");
            let _ = writeln!(out, "  local got, {names} = self:_wait({:?}, timeout)\n  if got then return {names} end\nend", e.name);
        }
    }
    let _ = write!(out, "\nreturn {class}\n");
    out
}

/// `scale: number; returns number, string?` (Lua has no annotations).
fn lua_signature(m: &Method) -> String {
    let ty = |t: Type| {
        let name = match t.kind {
            Kind::Int | Kind::Float => "number",
            Kind::Bool => "boolean",
            Kind::Str | Kind::Bytes => "string",
            Kind::List | Kind::Map => "table",
            Kind::Any => "any",
        };
        format!("{name}{}", if t.optional { "?" } else { "" })
    };
    let args = m.args.iter().filter(|a| !a.rest).map(|a| format!("{}: {}", a.name, ty(a.ty))).collect::<Vec<_>>().join(", ");
    let returns = m.returns.0.iter().map(|t| ty(*t)).collect::<Vec<_>>().join(", ");
    match (args.is_empty(), returns.is_empty()) {
        (true, true) => String::new(),
        (false, true) => args,
        (true, false) => format!("returns {returns}"),
        (false, false) => format!("{args}; returns {returns}"),
    }
}

// ------------------------------------------------------------------ Rust

fn rust_arg(t: Type) -> String {
    let name = match t.kind {
        Kind::Int => "i64",
        Kind::Float => "f64",
        Kind::Bool => "bool",
        Kind::Str => "&str",
        Kind::Bytes => "&[u8]",
        Kind::List => "&[Value]",
        Kind::Map => "&[(Value, Value)]",
        Kind::Any => return if t.optional { "Option<Value>".into() } else { "Value".into() },
    };
    if t.optional { format!("Option<{name}>") } else { name.to_string() }
}

fn rust_result(t: Type) -> String {
    let name = match t.kind {
        Kind::Int => "i64",
        Kind::Float => "f64",
        Kind::Bool => "bool",
        Kind::Str => "String",
        Kind::Bytes => "Vec<u8>",
        Kind::List => "Vec<Value>",
        Kind::Map => "Vec<(Value, Value)>",
        Kind::Any => return "Value".into(), // Value::Nil says "nothing" already
    };
    if t.optional { format!("Option<{name}>") } else { name.to_string() }
}

/// `T`, or `(T, U)`, and the expression that reads it from `r`.
fn rust_values(types: &[Type]) -> (String, String) {
    match types {
        [one] => (rust_result(*one), "r.get(0)?".to_string()),
        _ => (
            format!("({})", types.iter().map(|t| rust_result(*t)).collect::<Vec<_>>().join(", ")),
            format!("({})", (0..types.len()).map(|i| format!("r.get({i})?")).collect::<Vec<_>>().join(", ")),
        ),
    }
}

/// A Rust module with one struct over `ecm_peripheral::Device`.
pub fn rust(d: &Definition) -> String {
    let class = &d.class;
    let mut out = String::new();
    let doc = if d.doc.trim().is_empty() { format!("{class}.") } else { d.doc.clone() };
    comment(&mut out, "//! ", &doc);
    let types: Vec<Type> =
        d.methods.iter().flat_map(|m| m.args.iter().map(|a| a.ty).chain(m.returns.0.iter().copied())).chain(d.events.iter().flat_map(|e| e.args.iter().map(|a| a.ty))).collect();
    let value = types.iter().any(|t| matches!(t.kind, Kind::List | Kind::Map | Kind::Any));
    let into = d.methods.iter().any(|m| m.args.iter().any(|a| !a.rest));
    let mut uses = vec!["Device"];
    if into {
        uses.push("IntoValue");
    }
    uses.push("Result");
    if value {
        uses.push("Value");
    }
    let _ = write!(out, "// {NOTICE}\n\nuse ecm_peripheral::{{{}}};\n", uses.join(", "));
    if !d.events.is_empty() {
        out.push_str("use std::time::Duration;\n");
    }
    let _ = write!(
        out,
        "\nconst TYPES: &[&str] = &[{}];\nconst REQUIRES: &[&str] = &[{}];\n\n\
         #[derive(Clone, Debug, PartialEq)]\npub struct {class}(Device);\n\nimpl {class} {{\n\
         \x20   /// The first one attached; an error if there is none.\n\
         \x20   pub fn find() -> Result<Self> {{\n        Device::find(TYPES, REQUIRES).map(Self)\n    }}\n\n\
         \x20   /// Every one attached.\n\
         \x20   pub fn find_all() -> Result<Vec<Self>> {{\n        Ok(Device::find_all(TYPES, REQUIRES)?.into_iter().map(Self).collect())\n    }}\n\n\
         \x20   /// The one attached as `name`; an error if that is something else.\n\
         \x20   pub fn wrap(name: &str) -> Result<Self> {{\n        Device::wrap(name, TYPES, REQUIRES).map(Self)\n    }}\n\n\
         \x20   /// The peripheral itself: its name, types, and any other method.\n\
         \x20   pub fn device(&self) -> &Device {{\n        &self.0\n    }}\n",
        quoted_list(&d.types),
        quoted_list(&d.requires)
    );
    for m in &d.methods {
        out.push('\n');
        comment(&mut out, "    /// ", &m.doc);
        let mut params = String::from("&self");
        let mut values = Vec::new();
        let mut rest = None;
        for a in &m.args {
            if a.rest {
                let _ = write!(params, ", {}: &[Value]", a.ident());
                rest = Some(a.ident());
            } else {
                let _ = write!(params, ", {}: {}", a.ident(), rust_arg(a.ty));
                values.push(format!("{}.into_value()", a.ident()));
            }
        }
        let returns = if m.returns.0.is_empty() { "()".to_string() } else { rust_values(&m.returns.0).0 };
        let _ = writeln!(out, "    pub fn {}({params}) -> Result<{returns}> {{", m.ident());
        let mut args = format!("vec![{}]", values.join(", "));
        let mut required = m.required().to_string();
        if let Some(rest) = rest {
            let _ = writeln!(out, "        let mut args = {args};\n        args.extend_from_slice({rest});");
            args = "args".to_string();
            required = "args.len()".to_string();
        }
        let call = format!("self.0.call({:?}, {required}, {args})?", m.name);
        let _ = match m.returns.0.as_slice() {
            [] => writeln!(out, "        {call}.none()"),
            [_] => writeln!(out, "        {call}.get(0)"),
            many => writeln!(out, "        let r = {call};\n        Ok({})", rust_values(many).1),
        };
        out.push_str("    }\n");
    }
    for e in &d.events {
        out.push('\n');
        let what = if e.args.is_empty() { "Whether it came within `timeout`".to_string() } else {
            format!("Its {}, or `None` after `timeout`", e.args.iter().map(|a| a.name.as_str()).collect::<Vec<_>>().join(", "))
        };
        comment(&mut out, "    /// ", &format!("{} {what} (`None` waits forever). Other events are dropped while waiting.", e.doc.trim()));
        let types: Vec<Type> = e.args.iter().map(|a| a.ty).collect();
        let name = free(e.method.clone());
        if types.is_empty() {
            let _ = writeln!(
                out,
                "    pub fn {name}(&self, timeout: Option<Duration>) -> Result<bool> {{\n        Ok(self.0.wait_event({:?}, timeout)?.is_some())\n    }}",
                e.name
            );
        } else {
            let (ty, get) = rust_values(&types);
            let _ = writeln!(
                out,
                "    pub fn {name}(&self, timeout: Option<Duration>) -> Result<Option<{ty}>> {{\n        let Some(r) = self.0.wait_event({:?}, timeout)? else {{ return Ok(None) }};\n        Ok(Some({get}))\n    }}",
                e.name
            );
        }
    }
    out.push_str("}\n");
    out
}
