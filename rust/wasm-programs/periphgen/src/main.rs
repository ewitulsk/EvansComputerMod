//! `periphgen`: typed peripheral APIs from a definition file.
//!
//!   periphgen draft NAME [FILE]          a definition of the peripheral attached as NAME
//!   periphgen python|lua|rust FILE [OUT] the API in that language
//!
//! Without FILE / OUT the text goes to the terminal.

use ecm_host_abi::peripheral;
use ecm_periphgen::{draft, lua, python, rust, Definition, Described};

const USAGE: &str = "usage: periphgen draft NAME [FILE]
       periphgen python|lua|rust DEFINITION [FILE]";

fn run(args: &[String]) -> Result<(), String> {
    let (what, from, to) = match args {
        [what, from] => (what.as_str(), from, None),
        [what, from, to] => (what.as_str(), from, Some(to)),
        _ => return Err(USAGE.to_string()),
    };
    let text = match what {
        "draft" => {
            let (types, methods) = peripheral::describe(from).map_err(|e| e.to_string())?;
            let methods: Vec<Described> = methods
                .into_iter()
                .map(|m| Described { name: m.name, doc: m.description, params: m.params, returns: m.returns })
                .collect();
            draft(&types, &methods)
        }
        "python" | "lua" | "rust" => {
            let source = std::fs::read_to_string(from).map_err(|e| format!("{from}: {e}"))?;
            let definition = Definition::parse(&source).map_err(|e| format!("{from}: {e}"))?;
            match what {
                "python" => python(&definition),
                "lua" => lua(&definition),
                _ => rust(&definition),
            }
        }
        _ => return Err(USAGE.to_string()),
    };
    match to {
        None => print!("{text}"),
        Some(path) => {
            std::fs::write(path, text).map_err(|e| format!("{path}: {e}"))?;
            println!("wrote {path}");
        }
    }
    Ok(())
}

fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    if let Err(e) = run(&args) {
        eprintln!("{}", if e == USAGE { e } else { format!("periphgen: {e}") });
        std::process::exit(1);
    }
}
