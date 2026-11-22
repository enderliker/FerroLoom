#[test]
fn command_usages_become_engine_commands() {
    let mut commands = Vec::new();

    crate::horizon::add_command_usages(&mut commands, "base test\n\nother\n");

    assert_eq!(commands.len(), 2);
    assert_eq!(commands[0].usage, "base test");
    assert_eq!(commands[0].level, 0);
    assert_eq!(commands[1].usage, "other");
}
