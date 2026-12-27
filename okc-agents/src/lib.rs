#[macro_use]
extern crate lazy_static;
#[macro_use]
extern crate slog;
extern crate slog_async;
extern crate slog_envlogger;
extern crate slog_term;
extern crate tokio;

pub mod utils {
	use std::error::Error;
	use std::fmt::{Display, Formatter};
	use std::future::Future;
	use std::process::{Command, Stdio};
	use std::sync::Mutex;
	use slog::{Drain, Logger};
	use slog_async::{Async, AsyncGuard};
	use slog_term::{FullFormat, TermDecorator};

	pub type Result = std::result::Result<(), Box<dyn Error>>;

	#[derive(Debug)]
	pub struct StringError(pub String);

	impl Display for StringError {
		fn fmt(&self, f: &mut Formatter) -> std::result::Result<(), std::fmt::Error> {
			self.0.fmt(f)
		}
	}

	impl Error for StringError {}

	impl StringError {
		pub fn new(s: impl AsRef<str>) -> Self {
			Self(s.as_ref().to_owned())
		}
	}

	pub fn get_token() -> std::result::Result<String, StringError> {
		let token = match std::env::var("OKC_AGENT_TOKEN") {
			Ok(token) => token,
			Err(_) => {
				let home = std::env::var_os("HOME").ok_or_else(|| StringError::new(
					"OkcAgent token not found. Run the OkcAgent setup in Termux (writes ~/.config/okcagent/token) or set OKC_AGENT_TOKEN."
				))?;
				let path = std::path::Path::new(&home).join(".config/okcagent/token");
				std::fs::read_to_string(path).map_err(|_| StringError::new(
					"OkcAgent token not found. Run the OkcAgent setup in Termux (writes ~/.config/okcagent/token) or set OKC_AGENT_TOKEN."
				))?
			}
		};
		let token = token.trim();
		if token.is_empty() {
			return Err(StringError::new(
				"OkcAgent token is empty. Run the OkcAgent setup in Termux (writes ~/.config/okcagent/token) or set OKC_AGENT_TOKEN."
			));
		}
		Ok(token.to_owned())
	}


	lazy_static! {
		pub static ref LOG_GUARD: Mutex<Option<AsyncGuard>> = Mutex::new(None);
	}

	pub fn spawn_am_broadcast(args: &[&str], logger: &Logger) -> std::io::Result<()> {
		// Termux's am wrapper pumps STDIN_FILENO in a background thread. Null it
		// so that the wrapper does not consume the agent's stdin or keep its
		// pump thread alive, and keep the wait detached so a slow am cannot
		// block the runtime.
		let mut child = match Command::new("am")
			.args(args)
			.stdin(Stdio::null())
			.stdout(Stdio::null())
			.stderr(Stdio::null())
			.spawn()
		{
			Ok(child) => child,
			Err(e) => {
				error!(logger, "failed to send broadcast: {:?}", e);
				return Err(e);
			}
		};
		std::thread::spawn(move || {
			let _ = child.wait();
		});
		Ok(())
	}

	pub fn exit_process(code: i32) -> ! {
		if let Some(guard) = LOG_GUARD.lock().unwrap().take() {
			std::mem::drop(guard);
		}
		std::process::exit(code)
	}

	#[tokio::main]
	pub async fn lib_main<T>(run: impl FnOnce(Logger) -> T) where T: Future<Output = Result> {
		if std::env::var("RUST_LOG").map(|s| s.is_empty()).unwrap_or(true) {
			std::env::set_var("RUST_LOG", "warn");
		}
		let drain = FullFormat::new(TermDecorator::new().stderr().build()).build().ignore_res();
		let drain = slog_envlogger::new(drain).ignore_res();
		let (drain, guard) = Async::new(drain).build_with_guard();
		*LOG_GUARD.lock().unwrap() = Some(guard);
		let logger = Logger::root(drain.ignore_res(), o!());
		if let Err(e) = run(logger.clone()).await {
			error!(logger, "{:?}", e);
			exit_process(1);
		}
	}
}
