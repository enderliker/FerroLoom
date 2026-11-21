use mod_api::{ClientChatEvent, ClientChatReceivedEvent, Flow, Text};

#[test]
fn plain_text_reads_literals_and_their_children() {
    let text = Text::literal("hello").append(Text::literal(" world"));

    assert_eq!(crate::horizon::text_plain(&text), "hello world");
}

#[test]
fn a_cancelled_send_keeps_the_line_and_cancels_the_hook() {
    let mut message = String::from("blocked");
    let mut event = ClientChatEvent {
        player_id: 0,
        player_uuid: 0,
        original_message: "blocked",
        message: &mut message,
        cancelled: false,
    };

    assert_eq!(
        crate::horizon::apply_chat_send(&mut event, "C"),
        Flow::Cancel
    );
    assert_eq!(message, "blocked");
}

#[test]
fn a_modified_send_replaces_the_line() {
    let mut message = String::from("hello");
    let mut event = ClientChatEvent {
        player_id: 0,
        player_uuid: 0,
        original_message: "hello",
        message: &mut message,
        cancelled: false,
    };

    assert_eq!(
        crate::horizon::apply_chat_send(&mut event, "Mhello!"),
        Flow::Continue
    );
    assert_eq!(message, "hello!");
}

#[test]
fn a_modified_received_line_becomes_new_plain_text() {
    let mut text = Text::literal("hello");
    let mut event = ClientChatReceivedEvent {
        system: true,
        overlay: false,
        sender: 0,
        chat_type: None,
        player_message: None,
        message: &mut text,
        cancelled: false,
    };

    assert_eq!(
        crate::horizon::apply_chat_received(&mut event, "Mbye"),
        Flow::Continue
    );
    assert_eq!(crate::horizon::text_plain(&text), "bye");
}

#[test]
fn a_cancelled_received_line_keeps_its_text_and_cancels() {
    let mut text = Text::literal("hello");
    let mut event = ClientChatReceivedEvent {
        system: true,
        overlay: false,
        sender: 0,
        chat_type: None,
        player_message: None,
        message: &mut text,
        cancelled: false,
    };

    assert_eq!(
        crate::horizon::apply_chat_received(&mut event, "C"),
        Flow::Cancel
    );
    assert_eq!(crate::horizon::text_plain(&text), "hello");
}
