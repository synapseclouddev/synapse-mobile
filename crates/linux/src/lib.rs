//! Runs a command in another app. The client stands in for `sh` beside the agent, and the server starts the command where
//! no key is. They share one connected socket and no files.
#![cfg(unix)]

#[cfg(target_os = "android")]
mod android;
pub mod client;
mod files;
pub mod server;
mod wire;

#[cfg(test)]
mod tests;
