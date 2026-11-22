use std::io::Write;
use std::path::PathBuf;
use std::sync::OnceLock;
use std::sync::atomic::{AtomicU64, Ordering};

use mod_api::runtime::Flow;
use mod_api::{ClientHost, KeyRegistration, Registrar, RegistrationContext};

use crate::bridge::registrations::{self, PendingRegistrations};
use crate::bridge::upcall::{TickHost, on_client_tick};
use crate::bridge::window::EngineWindow;
use crate::bridge::writes::{WriteOp, WriteQueue, WriteSink, with_queue};
use crate::jvm::{Arg, Jvm, JvmConfig, LocateSources, locate};
use crate::settings::Settings;

static JVM: OnceLock<Jvm> = OnceLock::new();
static TICKS: AtomicU64 = AtomicU64::new(0);
static REGISTRATIONS: OnceLock<PendingRegistrations> = OnceLock::new();
static FOV_ERROR_LOGGED: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
static LAST_FOV: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(u32::MAX);
static KEY_STATE: std::sync::Mutex<Vec<bool>> = std::sync::Mutex::new(Vec::new());

/// The line `compute_fov_modifier` logs when a mod changed the scale (zoom in or out).
pub(crate) fn fov_line(base: f32, modifier: f32) -> String {
    format!("fov: modifier {modifier:.4} (base {base:.4})")
}

/// The mod's own log, beside the game's files (`<instance home>/ferroloom.log`).
fn log_line(message: &str) {
    eprintln!("[ferroloom] {message}");
    let Some(home) = std::env::var_os("HOME") else {
        return;
    };
    let path = PathBuf::from(home).join(".local/share/horizon/ferroloom.log");
    if let Ok(mut file) = std::fs::OpenOptions::new()
        .create(true)
        .append(true)
        .open(path)
    {
        let _ = writeln!(file, "{message}");
    }
}

struct ClientWindow<'a> {
    host: &'a mut dyn ClientHost,
}

impl EngineWindow for ClientWindow<'_> {
    fn read_player_pos(&self) -> Option<[f64; 3]> {
        // The player's read lives behind camera() on ClientHost; entity_position is not in the
        // client host union in this SDK build.
        self.host.camera().map(|camera| camera.position)
    }

    fn log(&mut self, message: &str) {
        log_line(message);
    }

    fn send_chat(&mut self, message: &str) {
        match self.host.send_chat(message) {
            Ok(()) => log_line(&format!("chat: {message}")),
            Err(reason) => log_line(&format!("chat failed: {reason}")),
        }
    }

    fn chat_line(&mut self, message: &str) {
        match self.host.chat_line(mod_api::Text::literal(message)) {
            Ok(()) => log_line(&format!("chat line: {message}")),
            Err(reason) => log_line(&format!("chat line failed: {reason}")),
        }
    }
}

pub fn register(context: &RegistrationContext, registrar: &mut dyn Registrar) {
    let settings = Settings::from_env();
    let Some(lib_dir) = settings.lib_dir.clone() else {
        context
            .message("FerroLoom: set FERROLOOM_LIB_DIR to the folder with ferroloom-runtime.jar");
        return;
    };
    for required in [
        "ferroloom-runtime.jar",
        "ferroloom-loader.jar",
        "ferro-shim.jar",
    ] {
        let jar = lib_dir.join(required);
        if !jar.is_file() {
            let message = format!(
                "FerroLoom: {} not found; set FERROLOOM_LIB_DIR to the staged runtime folder",
                jar.display()
            );
            log_line(&format!("register failed: {message}"));
            context.message(&message);
            return;
        }
    }

    log_line(&format!(
        "register: lib_dir={:?} java_home={:?} xmx={}",
        settings.lib_dir, settings.java_home, settings.xmx_mib
    ));
    let mut progress = context.progress("FerroLoom", 2).ok();
    let env_home = std::env::var_os("JAVA_HOME").map(PathBuf::from);
    // Plan 1 dev fallback: the launcher does not pass JAVA_HOME to the game, so a system JDK
    // under /usr/lib/jvm is still found.
    let mut roots = settings.minecraft_roots.clone();
    if env_home.is_none() {
        roots.push(PathBuf::from("/usr/lib/jvm"));
    }
    let found = locate(LocateSources {
        explicit: settings.java_home.as_deref(),
        minecraft_roots: &roots,
        java_home: env_home.as_deref(),
    });
    let home = match found {
        Ok(home) => home,
        Err(error) => {
            log_line(&format!("register failed: {error}"));
            context.message(&format!("FerroLoom: {error}"));
            return;
        }
    };
    if let Some(progress) = progress.as_mut() {
        progress.step();
    }

    let classpath = match registrations::classpath(&lib_dir) {
        Ok(classpath) => classpath,
        Err(error) => {
            log_line(&format!("register failed: {error}"));
            context.message(&format!("FerroLoom: {error}"));
            return;
        }
    };
    let game_dir = std::env::var_os("HOME")
        .map(|home| PathBuf::from(home).join(".local/share/horizon"))
        .unwrap_or_else(|| PathBuf::from("."));
    let config = JvmConfig {
        java_home: home.path,
        classpath,
        xmx_mib: settings.xmx_mib,
        options: vec![
            format!("-Dferro.modsDir={}", settings.mods_dir.display()),
            format!("-Dferro.cacheDir={}", settings.cache_dir.display()),
            format!("-Dferro.shimDir={}", lib_dir.display()),
            format!("-Dferro.gameDir={}", game_dir.display()),
            // FerroFabric-API is a builtin mod, not part of the parent class path; the provider
            // adds it to Knot when this jar exists.
            format!(
                "-Dferro.apiJar={}",
                lib_dir.join("ferrofabric-api.jar").display()
            ),
        ],
    };
    match Jvm::start(&config) {
        Ok(jvm) => {
            match jvm.call_static_string(
                "dev/ferroloom/loader/FerroBootstrap",
                "start",
                "()Ljava/lang/String;",
                &[],
            ) {
                Ok(report) => {
                    let pending = PendingRegistrations::parse(&report);
                    for key in &pending.keys {
                        log_line(&key.describe());
                        registrar.register_key_mapping(KeyRegistration::new(
                            &format!("{}_{}", key.mod_id, key.key_id),
                            &key.default_key,
                        ));
                    }
                    for message in &pending.logs {
                        log_line(message);
                    }
                    for failure in &pending.failed {
                        log_line(&format!("mod failed: {failure}"));
                    }
                    log_line(&format!(
                        "JVM ready; loader started; {} key(s), {} command(s), hud={}",
                        pending.keys.len(),
                        pending.commands.len(),
                        pending.hud
                    ));
                    context.message("FerroLoom: Fabric Loader ready");
                    let _ = REGISTRATIONS.set(pending);
                }
                Err(error) => {
                    log_line(&format!("loader start failed: {error}"));
                    context.message(&format!("FerroLoom: {error}"));
                }
            }
            let _ = JVM.set(jvm);
            if let Some(progress) = progress.as_mut() {
                progress.step();
            }
        }
        Err(error) => {
            log_line(&format!("register failed: {error}"));
            context.message(&format!("FerroLoom: {error}"));
        }
    }
}

pub fn compute_fov_modifier(event: &mut mod_api::ComputeFovModifierEvent<'_>) {
    let Some(jvm) = JVM.get() else {
        return;
    };
    let outcome = jvm.call_static_f32(
        "dev/ferroloom/loader/FerroBootstrap",
        "computeFovModifier",
        "(FFZ)F",
        &[Arg::Float(event.base), Arg::Float(0.0), Arg::Int(0)],
    );
    match outcome {
        Ok(value) if value.is_finite() && value > 0.0 => {
            event.modifier = value;
            let bits = value.to_bits();
            if LAST_FOV.swap(bits, Ordering::Relaxed) != bits {
                log_line(&fov_line(event.base, value));
            }
        }
        Ok(_) => {}
        Err(error) => {
            if !FOV_ERROR_LOGGED.swap(true, Ordering::Relaxed) {
                log_line(&format!("compute_fov_modifier failed: {error}"));
            }
        }
    }
}

/// Reads the engine's component tree as the plain text a message event exposes. Literals and
/// their children are what chat lines carry; an unresolved translation keeps its key (or its
/// fallback), and an inline object contributes nothing because its fallback is the only text it
/// would show and the engine has already replaced it in the line.
pub(crate) fn text_plain(text: &mod_api::Text) -> String {
    let mut plain = String::new();
    append_plain(text, &mut plain);
    plain
}

fn append_plain(text: &mod_api::Text, plain: &mut String) {
    use mod_api::text::TextContent;

    match &text.content {
        TextContent::Literal(value) => plain.push_str(value),
        TextContent::Translatable {
            key,
            fallback,
            arguments,
        } => {
            match fallback.as_deref() {
                Some(fallback) => plain.push_str(fallback),
                None => plain.push_str(key),
            }
            for argument in arguments {
                append_plain(argument, plain);
            }
        }
        TextContent::Keybind(name) => plain.push_str(name),
        _ => {}
    }
    for child in &text.children {
        append_plain(child, plain);
    }
}

/// The Java side answers with one opcode: `C` cancels, `M<text>` replaces the line.
pub(crate) fn apply_chat_send(event: &mut mod_api::ClientChatEvent<'_>, result: &str) -> Flow {
    match result.chars().next() {
        Some('C') => Flow::Cancel,
        Some('M') => {
            *event.message = result[1..].to_string();
            Flow::Continue
        }
        _ => Flow::Continue,
    }
}

/// `client_chat` runs the send listeners through the bridge; a cancelled line never leaves.
pub fn client_chat(host: &mut dyn ClientHost, event: &mut mod_api::ClientChatEvent<'_>) -> Flow {
    let Some(jvm) = JVM.get() else {
        return Flow::Continue;
    };
    let mut writes = WriteQueue::new();
    let outcome = with_queue(&mut writes, || {
        jvm.call_static_string(
            "dev/ferroloom/loader/FerroBootstrap",
            "onChatSend",
            "(Ljava/lang/String;)Ljava/lang/String;",
            &[Arg::Text(event.message.clone())],
        )
    });
    let mut sink = HostSink { host };
    log_drain(writes.drain(&mut sink));
    match outcome {
        Ok(result) => apply_chat_send(event, &result),
        Err(error) => {
            log_line(&format!("chat send failed: {error}"));
            Flow::Continue
        }
    }
}

/// `C` hides the line, `M<text>` shows new plain text (the engine line's styles are lost, which
/// docs/ferrofabric-deviations.md records).
pub(crate) fn apply_chat_received(
    event: &mut mod_api::ClientChatReceivedEvent<'_>,
    result: &str,
) -> Flow {
    match result.chars().next() {
        Some('C') => Flow::Cancel,
        Some('M') => {
            *event.message = mod_api::Text::literal(&result[1..]);
            Flow::Continue
        }
        _ => Flow::Continue,
    }
}

/// `client_chat_received` hands the line to the receive listeners and applies their answer back
/// to the engine's component tree.
pub fn client_chat_received(
    host: &mut dyn ClientHost,
    event: &mut mod_api::ClientChatReceivedEvent<'_>,
) -> Flow {
    let Some(jvm) = JVM.get() else {
        return Flow::Continue;
    };
    let message = text_plain(event.message);
    let (has_player_message, player_body, signed, timestamp_ms) = match event.player_message {
        Some(info) => (true, info.body.clone(), info.signed, info.timestamp_ms),
        None => (false, String::new(), false, 0),
    };
    let chat_type = event.chat_type.unwrap_or_default().to_string();
    let mut writes = WriteQueue::new();
    let outcome = with_queue(&mut writes, || {
        jvm.call_static_string(
            "dev/ferroloom/loader/FerroBootstrap",
            "onChatReceived",
            "(ZZLjava/lang/String;Ljava/lang/String;ZLjava/lang/String;ZJ)Ljava/lang/String;",
            &[
                Arg::Int(if event.system { 1 } else { 0 }),
                Arg::Int(if event.overlay { 1 } else { 0 }),
                Arg::Text(chat_type),
                Arg::Text(message),
                Arg::Int(if has_player_message { 1 } else { 0 }),
                Arg::Text(player_body),
                Arg::Int(if signed { 1 } else { 0 }),
                Arg::Long(timestamp_ms),
            ],
        )
    });
    let mut sink = HostSink { host };
    log_drain(writes.drain(&mut sink));
    match outcome {
        Ok(result) => apply_chat_received(event, &result),
        Err(error) => {
            log_line(&format!("chat receive failed: {error}"));
            Flow::Continue
        }
    }
}

/// The code a Java interaction listener returns, mapped to the engine's result.
pub(crate) fn interaction_result(code: i32) -> mod_api::InteractionResult {
    match code {
        1 => mod_api::InteractionResult::Success,
        2 => mod_api::InteractionResult::SuccessServer,
        3 => mod_api::InteractionResult::Consume,
        4 => mod_api::InteractionResult::Fail,
        5 => mod_api::InteractionResult::TryWithEmptyHand,
        _ => mod_api::InteractionResult::Pass,
    }
}

/// A pass leaves the engine's own click in place; any other result cancels it with that value.
pub(crate) fn apply_click_result(result: &mut mod_api::InteractionResult, code: i32) -> Flow {
    if code == 0 {
        Flow::Continue
    } else {
        *result = interaction_result(code);
        Flow::Cancel
    }
}

fn hand_index(hand: mod_api::Hand) -> i32 {
    match hand {
        mod_api::Hand::Off => 1,
        mod_api::Hand::Main => 0,
    }
}

/// FerroLoom is a client-only host: a both-side hook runs its Java listeners on the client half
/// only, so one click does not call them twice.
fn client_side(host: mod_api::HostSide<'_>) -> Option<&mut dyn ClientHost> {
    match host {
        mod_api::HostSide::Client(client) => Some(client),
        mod_api::HostSide::Server(_) => None,
    }
}

pub fn right_click_block(
    host: mod_api::HostSide<'_>,
    event: &mut mod_api::RightClickBlockEvent<'_>,
) -> Flow {
    let Some(client) = client_side(host) else {
        return Flow::Continue;
    };
    let Some(jvm) = JVM.get() else {
        return Flow::Continue;
    };
    let click = event.click;
    let [x, y, z] = click.pos;
    let [face_x, face_y, face_z] = click.hit.face;
    let count = click.stack.map_or(0, |stack| stack.count() as i32);
    let mut writes = WriteQueue::new();
    let outcome = with_queue(&mut writes, || {
        jvm.call_static_int(
            "dev/ferroloom/loader/FerroBootstrap",
            "onUseBlock",
            "(IIIIIIII)I",
            &[
                Arg::Int(hand_index(click.hand)),
                Arg::Int(x),
                Arg::Int(y),
                Arg::Int(z),
                Arg::Int(face_x),
                Arg::Int(face_y),
                Arg::Int(face_z),
                Arg::Int(count),
            ],
        )
    });
    let mut sink = HostSink { host: client };
    log_drain(writes.drain(&mut sink));
    match outcome {
        Ok(code) => apply_click_result(event.cancellation_result, code),
        Err(error) => {
            log_line(&format!("right_click_block failed: {error}"));
            Flow::Continue
        }
    }
}

pub fn right_click_item(
    host: mod_api::HostSide<'_>,
    event: &mut mod_api::RightClickItemEvent<'_>,
) -> Flow {
    let Some(client) = client_side(host) else {
        return Flow::Continue;
    };
    let Some(jvm) = JVM.get() else {
        return Flow::Continue;
    };
    let count = event.click.stack.count() as i32;
    let mut writes = WriteQueue::new();
    let outcome = with_queue(&mut writes, || {
        jvm.call_static_int(
            "dev/ferroloom/loader/FerroBootstrap",
            "onUseItem",
            "(II)I",
            &[Arg::Int(hand_index(event.click.hand)), Arg::Int(count)],
        )
    });
    let mut sink = HostSink { host: client };
    log_drain(writes.drain(&mut sink));
    match outcome {
        Ok(code) => apply_click_result(event.cancellation_result, code),
        Err(error) => {
            log_line(&format!("right_click_item failed: {error}"));
            Flow::Continue
        }
    }
}

pub fn entity_interact(
    host: mod_api::HostSide<'_>,
    event: &mut mod_api::EntityInteractEvent<'_>,
) -> Option<mod_api::InteractionResult> {
    let Some(client) = client_side(host) else {
        return None;
    };
    let Some(jvm) = JVM.get() else {
        return None;
    };
    let count = event.stack.map_or(0, |stack| stack.count() as i32);
    let mut writes = WriteQueue::new();
    let outcome = with_queue(&mut writes, || {
        jvm.call_static_int(
            "dev/ferroloom/loader/FerroBootstrap",
            "onUseEntity",
            "(III)I",
            &[
                Arg::Int(hand_index(event.hand)),
                Arg::Int(event.entity),
                Arg::Int(count),
            ],
        )
    });
    let mut sink = HostSink { host: client };
    log_drain(writes.drain(&mut sink));
    match outcome {
        Ok(0) => None,
        Ok(code) => Some(interaction_result(code)),
        Err(error) => {
            log_line(&format!("entity_interact failed: {error}"));
            None
        }
    }
}

pub fn client_stopping(host: &mut dyn ClientHost) {
    log_line("client stopping");
    lifecycle(host, "onClientStopping", "()V", &[]);
}

pub fn client_level_load(host: &mut dyn ClientHost, dimension: &str) {
    log_line(&format!("client level load: {dimension}"));
    lifecycle(
        host,
        "onClientLevelLoad",
        "(Ljava/lang/String;)V",
        &[Arg::Text(dimension.to_string())],
    );
}

pub fn client_level_unload(host: &mut dyn ClientHost, dimension: &str) {
    log_line(&format!("client level unload: {dimension}"));
    lifecycle(
        host,
        "onClientLevelUnload",
        "(Ljava/lang/String;)V",
        &[Arg::Text(dimension.to_string())],
    );
}

/// Runs a lifecycle hook on the JVM thread and drains what Java queued for the host.
fn lifecycle(host: &mut dyn ClientHost, method: &str, signature: &str, args: &[Arg]) {
    let Some(jvm) = JVM.get() else {
        return;
    };
    let mut writes = WriteQueue::new();
    let outcome = with_queue(&mut writes, || {
        jvm.call_static_void(
            "dev/ferroloom/loader/FerroBootstrap",
            method,
            signature,
            args,
        )
    });
    let mut sink = HostSink { host };
    log_drain(writes.drain(&mut sink));
    if let Err(error) = outcome {
        log_line(&format!("{method} failed: {error}"));
    }
}

pub fn client_setup(host: &mut dyn ClientHost) {
    let Some(jvm) = JVM.get() else {
        return;
    };
    let mut writes = WriteQueue::new();
    let outcome = with_queue(&mut writes, || {
        jvm.call_static_void(
            "dev/ferroloom/loader/FerroBootstrap",
            "onClientSetup",
            "()V",
            &[],
        )
    });
    let mut sink = HostSink { host };
    log_drain(writes.drain(&mut sink));
    match outcome {
        // The Java side logs "client setup: entrypoints ran at registration"; a success line
        // here would duplicate it and drift from docs/smoke.md.
        Ok(()) => {}
        Err(error) => log_line(&format!("client setup failed: {error}")),
    }
}

fn send_key_binding(jvm: &Jvm, key: &crate::bridge::registrations::KeyRequest, bound: &str) {
    if let Err(error) = jvm.call_static_void(
        "dev/ferroloom/loader/FerroBootstrap",
        "setKeyBinding",
        "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V",
        &[
            Arg::Text(key.mod_id.clone()),
            Arg::Text(key.key_id.clone()),
            Arg::Text(bound.to_string()),
        ],
    ) {
        log_line(&format!("key binding dispatch failed: {error}"));
    }
}

fn send_key(jvm: &Jvm, key: &crate::bridge::registrations::KeyRequest, down: bool) {
    if let Err(error) = jvm.call_static_void(
        "dev/ferroloom/loader/FerroBootstrap",
        "onKey",
        "(Ljava/lang/String;Ljava/lang/String;Z)V",
        &[
            Arg::Text(key.mod_id.clone()),
            Arg::Text(key.key_id.clone()),
            Arg::Int(i32::from(down)),
        ],
    ) {
        log_line(&format!("key dispatch failed: {error}"));
    }
}

/// Adds each usage FerroFabric-API's dispatcher lists as an engine command every player may run.
pub(crate) fn add_command_usages(commands: &mut Vec<mod_api::Command>, usages: &str) {
    for usage in usages
        .lines()
        .map(str::trim)
        .filter(|usage| !usage.is_empty())
    {
        commands.push(mod_api::Command::new(usage));
    }
}

/// The engine's `register_client_commands` hook: the API built its Brigadier dispatcher after the
/// entrypoints, so its usages are what the engine lists for completion and colouring.
pub fn register_client_commands(event: &mut mod_api::RegisterClientCommandsEvent<'_>) {
    let Some(jvm) = JVM.get() else {
        return;
    };
    match jvm.call_static_string(
        "dev/ferroloom/loader/FerroBootstrap",
        "clientCommandUsages",
        "()Ljava/lang/String;",
        &[],
    ) {
        Ok(usages) => add_command_usages(event.commands, &usages),
        Err(error) => log_line(&format!("client command registration failed: {error}")),
    }
}

pub fn command(host: &mut dyn ClientHost, command: &str) -> bool {
    let Some(jvm) = JVM.get() else {
        return false;
    };
    // Brigadier runs first: a client command it knows is handled here, and one it does not know
    // falls through so the engine can send it to the server.
    let mut writes = WriteQueue::new();
    let handled = with_queue(&mut writes, || {
        jvm.call_static_bool(
            "dev/ferroloom/loader/FerroBootstrap",
            "onClientCommand",
            "(Ljava/lang/String;)Z",
            &[Arg::Text(command.to_string())],
        )
    });
    let mut sink = HostSink { host };
    log_drain(writes.drain(&mut sink));
    match handled {
        Ok(true) => return true,
        Ok(false) => {}
        Err(error) => log_line(&format!("client command dispatch failed: {error}")),
    }

    // Then the dev API's command listeners from Plan 2.
    let mut writes = WriteQueue::new();
    let handled = with_queue(&mut writes, || {
        jvm.call_static_bool(
            "dev/ferroloom/loader/FerroBootstrap",
            "onCommand",
            "(Ljava/lang/String;)Z",
            &[Arg::Text(command.to_string())],
        )
    });
    let mut sink = HostSink { host };
    log_drain(writes.drain(&mut sink));
    match handled {
        Ok(handled) => handled,
        Err(error) => {
            log_line(&format!("command dispatch failed: {error}"));
            false
        }
    }
}

fn log_drain(report: crate::bridge::writes::DrainReport) {
    for (index, reason) in report.failed {
        log_line(&format!("write {index} failed: {reason}"));
    }
}

/// Applies what a mod asked for from a hook that has no tick queue of its own.
pub struct HostSink<'a> {
    pub host: &'a mut dyn ClientHost,
}

impl WriteSink for HostSink<'_> {
    fn apply(&mut self, op: WriteOp) -> Result<(), String> {
        match op {
            WriteOp::Log(text) => {
                log_line(&text);
                Ok(())
            }
            WriteOp::Chat(text) => self.host.send_chat(&text),
            WriteOp::ChatLine(text) => match self.host.chat_line(mod_api::Text::literal(&text)) {
                Ok(()) => Ok(()),
                Err(reason) => Err(format!("chat line failed: {reason}")),
            },
            WriteOp::HudText { .. } | WriteOp::HudFill { .. } | WriteOp::HudFillGradient { .. } => {
                Err("a HUD draw outside the HUD layer".to_string())
            }
        }
    }
}

pub fn register_gui_layers(event: &mut mod_api::RegisterGuiLayersEvent<'_>) {
    let dev_hud = REGISTRATIONS
        .get()
        .is_some_and(|registrations| registrations.hud);
    let api_hud = JVM.get().is_some_and(|jvm| {
        jvm.call_static_bool(
            "dev/ferroloom/loader/FerroBootstrap",
            "hasHudElements",
            "()Z",
            &[],
        )
        .unwrap_or(false)
    });
    if dev_hud || api_hud {
        event.layers.push(mod_api::GuiLayer {
            id: "ferroloom:hud".to_string(),
            placement: mod_api::GuiLayerPlacement::AboveAll,
        });
        log_line("hud layer registered");
    }
}

/// The draw ops Java queued while it ran a HUD element, one per line: `TEXT`, `FILL` or
/// `GRADIENT`, tab-separated. Unknown lines are ignored.
pub(crate) fn decode_hud_ops(ops: &str) -> Vec<WriteOp> {
    ops.lines()
        .filter_map(|line| {
            let mut fields = line.split('\t');
            match fields.next()? {
                "TEXT" => Some(WriteOp::HudText {
                    x: fields.next()?.parse().ok()?,
                    y: fields.next()?.parse().ok()?,
                    argb: fields.next()?.parse().ok()?,
                    shadow: fields.next()? == "true",
                    text: fields.next().unwrap_or_default().to_string(),
                }),
                "FILL" => Some(WriteOp::HudFill {
                    rect: [
                        fields.next()?.parse().ok()?,
                        fields.next()?.parse().ok()?,
                        fields.next()?.parse().ok()?,
                        fields.next()?.parse().ok()?,
                    ],
                    argb: fields.next()?.parse().ok()?,
                }),
                "GRADIENT" => Some(WriteOp::HudFillGradient {
                    rect: [
                        fields.next()?.parse().ok()?,
                        fields.next()?.parse().ok()?,
                        fields.next()?.parse().ok()?,
                        fields.next()?.parse().ok()?,
                    ],
                    top: fields.next()?.parse().ok()?,
                    bottom: fields.next()?.parse().ok()?,
                }),
                _ => None,
            }
        })
        .collect()
}

struct HudSink<'a> {
    draw: &'a mut dyn mod_api::DrawContext,
}

impl WriteSink for HudSink<'_> {
    fn apply(&mut self, op: WriteOp) -> Result<(), String> {
        match op {
            WriteOp::Log(text) => {
                log_line(&text);
                Ok(())
            }
            WriteOp::Chat(text) => {
                log_line(&format!("chat (draw hook): {text}"));
                Ok(())
            }
            WriteOp::ChatLine(text) => {
                log_line(&format!("chat line (draw hook): {text}"));
                Ok(())
            }
            WriteOp::HudText {
                text,
                x,
                y,
                argb,
                shadow,
            } => {
                self.draw.text(&text, [x, y], argb, shadow);
                Ok(())
            }
            WriteOp::HudFill { rect, argb } => {
                self.draw.fill(rect, argb);
                Ok(())
            }
            WriteOp::HudFillGradient { rect, top, bottom } => {
                self.draw.fill_gradient(rect, top, bottom);
                Ok(())
            }
        }
    }
}

pub fn gui_layer_draw(event: &mut mod_api::GuiLayerDrawEvent<'_>) {
    if event.layer != "ferroloom:hud" {
        return;
    }
    let Some(jvm) = JVM.get() else {
        return;
    };
    match jvm.call_static_string(
        "dev/ferroloom/loader/FerroBootstrap",
        "hudLine",
        "()Ljava/lang/String;",
        &[],
    ) {
        Ok(line) if !line.is_empty() => event.draw.text(&line, [4.0, 4.0], 0xFFFF_FFFF, true),
        Ok(_) => {}
        Err(error) => log_line(&format!("hud read failed: {error}")),
    }

    let [width, height] = event.draw.size();
    let outcome = jvm.call_static_string(
        "dev/ferroloom/loader/FerroBootstrap",
        "drawHud",
        "(Ljava/lang/String;II)Ljava/lang/String;",
        &[
            Arg::Text(event.layer.to_string()),
            Arg::Int(width as i32),
            Arg::Int(height as i32),
        ],
    );
    match outcome {
        Ok(ops) => {
            let mut queue = WriteQueue::new();
            for op in decode_hud_ops(&ops) {
                queue.enqueue(op);
            }
            let mut sink = HudSink { draw: event.draw };
            log_drain(queue.drain(&mut sink));
        }
        Err(error) => log_line(&format!("hud draw failed: {error}")),
    }
}

fn dispatch_keys(jvm: &Jvm, host: &mut dyn ClientHost) {
    let Some(registrations) = REGISTRATIONS.get() else {
        return;
    };
    if registrations.keys.is_empty() {
        return;
    }
    let mut states = KEY_STATE.lock().unwrap();
    states.resize(registrations.keys.len(), false);
    for (index, key) in registrations.keys.iter().enumerate() {
        let mapping = format!("{}_{}", key.mod_id, key.key_id);
        // The player may rebind the key in Controls; push the name so getBoundKeyOf sees it.
        if let Some((bound, _modifiers)) = host.mod_key("ferroloom", &mapping) {
            send_key_binding(jvm, key, &bound);
        }
        let was = states[index];
        let down = host.is_down("ferroloom", &mapping);
        let clicked = host.consume_click("ferroloom", &mapping);
        if clicked && !down {
            send_key(jvm, key, true);
            send_key(jvm, key, false);
        } else {
            if down && !was {
                send_key(jvm, key, true);
            }
            if !down && was {
                send_key(jvm, key, false);
            }
        }
        states[index] = down;
    }
}

pub fn client_tick(host: &mut dyn ClientHost) {
    let Some(jvm) = JVM.get() else {
        return;
    };
    let tick = TICKS.fetch_add(1, Ordering::Relaxed);
    if tick < 3 || tick % 200 == 0 {
        log_line(&format!("client_tick_pre {tick}"));
    }
    // Reads stay on this thread: the engine checks the load phase per thread.
    let position = host.camera().map(|camera| camera.position);
    let mut writes = WriteQueue::new();
    // Key dispatch runs inside the write window so a listener's chat reaches the queue.
    with_queue(&mut writes, || dispatch_keys(jvm, host));
    let mut window = ClientWindow { host };
    match on_client_tick(
        jvm,
        tick,
        position,
        TickHost {
            window: &mut window,
            writes: &mut writes,
        },
    ) {
        Ok(report) if !report.failed.is_empty() => {
            log_line(&format!(
                "tick {tick}: {} queued writes failed",
                report.failed.len()
            ));
        }
        Ok(report) => {
            if report.applied > 0 && (tick < 3 || tick % 200 == 0) {
                log_line(&format!("tick {tick}: {} writes applied", report.applied));
            }
        }
        Err(error) => log_line(&format!("tick {tick} failed: {error}")),
    }
}
