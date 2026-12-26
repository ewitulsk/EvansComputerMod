//! What a typed peripheral API is built on, in Rust: a [`Device`] found by type
//! and methods, and the conversions between Rust types and peripheral
//! [`Value`]s. `periphgen rust` writes such APIs from a definition file
//! (docs/PERIPHERAL_APIS.md); one written by hand looks the same:
//!
//! ```ignore
//! pub struct Lamp(Device);
//!
//! impl Lamp {
//!     pub fn find() -> Result<Self> {
//!         Device::find(&["lamp"], &["setBrightness"]).map(Lamp)
//!     }
//!     pub fn set_brightness(&self, level: i64) -> Result<()> {
//!         self.0.call("setBrightness", 1, vec![level.into_value()])?.none()
//!     }
//! }
//! ```
//!
//! No typed API is needed to use a peripheral: `ecm_host_abi::peripheral`
//! calls any method of anything attached.

use ecm_host_abi::peripheral as abi;
use std::time::{Duration, Instant};

pub use ecm_host_abi::peripheral::{Error, Value};

pub type Result<T> = std::result::Result<T, Error>;

/// An attached peripheral.
#[derive(Clone, Debug, PartialEq)]
pub struct Device {
    name: String,
    types: Vec<String>,
}

impl Device {
    /// The first attached peripheral that is one of `types` and has every method of `requires`.
    pub fn find(types: &[&str], requires: &[&str]) -> Result<Device> {
        Device::find_all(types, requires)?
            .into_iter()
            .next()
            .ok_or_else(|| Error::Peripheral(format!("no {} attached", types.join(" or "))))
    }

    /// Every attached peripheral that is one of `types` and has every method of `requires`.
    pub fn find_all(types: &[&str], requires: &[&str]) -> Result<Vec<Device>> {
        let mut out = Vec::new();
        for (name, has) in abi::types()? {
            if is_one_of(&has, types) && missing(&name, requires)?.is_none() {
                out.push(Device { name, types: has });
            }
        }
        Ok(out)
    }

    /// The peripheral attached as `name`; an error if it is something else.
    pub fn wrap(name: &str, types: &[&str], requires: &[&str]) -> Result<Device> {
        let Some((_, has)) = abi::types()?.into_iter().find(|(n, _)| n == name) else {
            return Err(Error::Peripheral(format!("no peripheral named '{name}'")));
        };
        if !is_one_of(&has, types) {
            return Err(Error::Peripheral(format!("'{name}' is a {}, not a {}", has.join(", "), types.join(" or "))));
        }
        if let Some(method) = missing(name, requires)? {
            return Err(Error::Peripheral(format!("'{name}' is a {} without the method '{method}'", has.join(", "))));
        }
        Ok(Device { name: name.to_string(), types: has })
    }

    /// The name it is attached as (`"left"`).
    pub fn name(&self) -> &str {
        &self.name
    }

    pub fn types(&self) -> &[String] {
        &self.types
    }

    /// Call any method, with `args` past the first `required` left out when
    /// they are `Nil` at the end.
    pub fn call(&self, method: &str, required: usize, args: Vec<Value>) -> Result<Results> {
        let args = trimmed(args, required);
        abi::call_reply(&self.name, method, &args).map(|r| Results { values: r.into_values() })
    }

    /// This device's next `event`, without the event's name and the device's:
    /// `None` after `timeout`. Other events are dropped while waiting.
    pub fn wait_event(&self, event: &str, timeout: Option<Duration>) -> Result<Option<Results>> {
        let deadline = timeout.map(|t| Instant::now() + t);
        loop {
            let ms = match deadline {
                None => -1,
                Some(d) => d.saturating_duration_since(Instant::now()).as_millis().min(i32::MAX as u128) as i32,
            };
            let Some(mut values) = abi::wait_event(Some(event), ms)? else { return Ok(None) };
            if matches!(values.get(1), Some(Value::Str(n)) if *n == self.name) {
                values.drain(..2);
                return Ok(Some(Results { values }));
            }
        }
    }
}

fn is_one_of(has: &[String], types: &[&str]) -> bool {
    has.iter().any(|t| types.contains(&t.as_str()))
}

fn missing(name: &str, requires: &[&str]) -> Result<Option<String>> {
    if requires.is_empty() {
        return Ok(None);
    }
    let (_, methods) = abi::methods(name)?;
    Ok(requires.iter().find(|r| !methods.iter().any(|m| m == *r)).map(|r| r.to_string()))
}

fn trimmed(mut args: Vec<Value>, required: usize) -> Vec<Value> {
    while args.len() > required && args.last() == Some(&Value::Nil) {
        args.pop();
    }
    args
}

/// The values a method returned or an event carried.
#[derive(Clone, Debug, PartialEq)]
pub struct Results {
    values: Vec<Value>,
}

impl Results {
    pub fn none(self) -> Result<()> {
        Ok(())
    }

    /// Value `i` (from 0) as a `T`; one that isn't there is `Nil`.
    pub fn get<T: FromValue>(&self, i: usize) -> Result<T> {
        T::from_value(self.values.get(i).cloned().unwrap_or(Value::Nil))
    }

    pub fn into_values(self) -> Vec<Value> {
        self.values
    }
}

/// A Rust type a peripheral's value can become.
pub trait FromValue: Sized {
    fn from_value(value: Value) -> Result<Self>;
}

fn unexpected<T>(expected: &str, got: &Value) -> Result<T> {
    let got = match got {
        Value::Nil => "nothing",
        Value::Bool(_) => "a bool",
        Value::Int(_) | Value::Float(_) => "a number",
        Value::Str(_) => "a string",
        Value::Bytes(_) => "bytes",
        Value::List(_) => "a list",
        Value::Map(_) => "a map",
    };
    Err(Error::Peripheral(format!("the peripheral returned {got} where {expected} was expected")))
}

impl FromValue for Value {
    fn from_value(value: Value) -> Result<Self> {
        Ok(value)
    }
}

impl<T: FromValue> FromValue for Option<T> {
    fn from_value(value: Value) -> Result<Self> {
        match value {
            Value::Nil => Ok(None),
            v => T::from_value(v).map(Some),
        }
    }
}

impl FromValue for bool {
    fn from_value(value: Value) -> Result<Self> {
        match value {
            Value::Bool(b) => Ok(b),
            v => unexpected("a bool", &v),
        }
    }
}

/// Lua's numbers are all floats, so a whole float is an integer too.
impl FromValue for i64 {
    fn from_value(value: Value) -> Result<Self> {
        match value {
            Value::Int(i) => Ok(i),
            Value::Float(f) if f.fract() == 0.0 && f.abs() < 9.0e15 => Ok(f as i64),
            v => unexpected("a whole number", &v),
        }
    }
}

impl FromValue for f64 {
    fn from_value(value: Value) -> Result<Self> {
        match value {
            Value::Int(i) => Ok(i as f64),
            Value::Float(f) => Ok(f),
            v => unexpected("a number", &v),
        }
    }
}

impl FromValue for String {
    fn from_value(value: Value) -> Result<Self> {
        match value {
            Value::Str(s) => Ok(s),
            v => unexpected("a string", &v),
        }
    }
}

impl FromValue for Vec<u8> {
    fn from_value(value: Value) -> Result<Self> {
        match value {
            Value::Bytes(b) => Ok(b),
            Value::Str(s) => Ok(s.into_bytes()),
            v => unexpected("bytes", &v),
        }
    }
}

impl FromValue for Vec<Value> {
    fn from_value(value: Value) -> Result<Self> {
        match value {
            Value::List(items) => Ok(items),
            v => unexpected("a list", &v),
        }
    }
}

/// A list is a map from 1 up, as in Lua.
impl FromValue for Vec<(Value, Value)> {
    fn from_value(value: Value) -> Result<Self> {
        match value {
            Value::Map(entries) => Ok(entries),
            Value::List(items) => Ok(items.into_iter().enumerate().map(|(i, v)| (Value::Int(i as i64 + 1), v)).collect()),
            v => unexpected("a map", &v),
        }
    }
}

/// A Rust type that can be passed to a peripheral.
pub trait IntoValue {
    fn into_value(self) -> Value;
}

macro_rules! into_value {
    ($($t:ty => |$v:ident| $e:expr;)*) => {
        $(impl IntoValue for $t {
            fn into_value(self) -> Value {
                let $v = self;
                $e
            }
        })*
    };
}

into_value! {
    Value => |v| v;
    bool => |v| Value::Bool(v);
    i64 => |v| Value::Int(v);
    f64 => |v| Value::Float(v);
    &str => |v| Value::Str(v.to_string());
    &[u8] => |v| Value::Bytes(v.to_vec());
    &[Value] => |v| Value::List(v.to_vec());
    &[(Value, Value)] => |v| Value::Map(v.to_vec());
}

impl<T: IntoValue> IntoValue for Option<T> {
    fn into_value(self) -> Value {
        self.map_or(Value::Nil, T::into_value)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn whole_floats_are_integers_and_others_are_not() {
        assert_eq!(i64::from_value(Value::Float(3.0)), Ok(3));
        assert!(i64::from_value(Value::Float(3.5)).is_err());
        assert_eq!(f64::from_value(Value::Int(2)), Ok(2.0));
        assert_eq!(Option::<String>::from_value(Value::Nil), Ok(None));
        let e = String::from_value(Value::Nil).unwrap_err();
        assert!(e.to_string().contains("nothing where a string"), "{e}");
    }

    #[test]
    fn only_optional_arguments_are_left_out() {
        let args = || vec![Value::Int(1), Value::Nil, Value::Nil];
        assert_eq!(trimmed(args(), 1), [Value::Int(1)]);
        assert_eq!(trimmed(args(), 2), [Value::Int(1), Value::Nil]);
        assert_eq!(trimmed(vec![Value::Nil, Value::Int(1)], 0).len(), 2);
    }

    #[test]
    fn outside_a_computer_there_are_no_peripherals() {
        assert_eq!(Device::find(&["monitor"], &[]), Err(Error::Unavailable));
    }

    #[test]
    fn a_result_that_is_not_there_is_nil() {
        let r = Results { values: vec![Value::Int(7)] };
        assert_eq!(r.get::<i64>(0), Ok(7));
        assert_eq!(r.get::<Option<i64>>(1), Ok(None));
        assert!(r.get::<i64>(1).is_err());
    }
}
