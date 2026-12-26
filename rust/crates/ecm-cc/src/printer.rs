//! A ComputerCraft Printer. Needs the CC:Tweaked mod.
//! Start with new_page, write, then end_page. Columns and rows count from 1.
// Written by periphgen from a definition file; change that and run periphgen again.

use ecm_peripheral::{Device, IntoValue, Result};

const TYPES: &[&str] = &["printer"];
const REQUIRES: &[&str] = &["newPage", "endPage", "getInkLevel"];

#[derive(Clone, Debug, PartialEq)]
pub struct Printer(Device);

impl Printer {
    /// The first one attached; an error if there is none.
    pub fn find() -> Result<Self> {
        Device::find(TYPES, REQUIRES).map(Self)
    }

    /// Every one attached.
    pub fn find_all() -> Result<Vec<Self>> {
        Ok(Device::find_all(TYPES, REQUIRES)?.into_iter().map(Self).collect())
    }

    /// The one attached as `name`; an error if that is something else.
    pub fn wrap(name: &str) -> Result<Self> {
        Device::wrap(name, TYPES, REQUIRES).map(Self)
    }

    /// The peripheral itself: its name, types, and any other method.
    pub fn device(&self) -> &Device {
        &self.0
    }

    /// Start a page; false without ink or paper.
    pub fn new_page(&self) -> Result<bool> {
        self.0.call("newPage", 0, vec![])?.get(0)
    }

    /// Finish the page and put it in the output; false if there is no room.
    pub fn end_page(&self) -> Result<bool> {
        self.0.call("endPage", 0, vec![])?.get(0)
    }

    /// Write at the cursor on the page.
    pub fn write(&self, text: &str) -> Result<()> {
        self.0.call("write", 1, vec![text.into_value()])?.none()
    }

    /// Column and row.
    pub fn get_cursor_pos(&self) -> Result<(i64, i64)> {
        let r = self.0.call("getCursorPos", 0, vec![])?;
        Ok((r.get(0)?, r.get(1)?))
    }

    pub fn set_cursor_pos(&self, x: i64, y: i64) -> Result<()> {
        self.0.call("setCursorPos", 2, vec![x.into_value(), y.into_value()])?.none()
    }

    /// Columns and rows of the page.
    pub fn get_page_size(&self) -> Result<(i64, i64)> {
        let r = self.0.call("getPageSize", 0, vec![])?;
        Ok((r.get(0)?, r.get(1)?))
    }

    pub fn set_page_title(&self, title: Option<&str>) -> Result<()> {
        self.0.call("setPageTitle", 0, vec![title.into_value()])?.none()
    }

    pub fn get_ink_level(&self) -> Result<i64> {
        self.0.call("getInkLevel", 0, vec![])?.get(0)
    }

    pub fn get_paper_level(&self) -> Result<i64> {
        self.0.call("getPaperLevel", 0, vec![])?.get(0)
    }
}
