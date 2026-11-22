use mod_api::{Flow, InteractionResult};

#[test]
fn a_result_code_maps_to_the_engine_result() {
    assert_eq!(
        crate::horizon::interaction_result(0),
        InteractionResult::Pass
    );
    assert_eq!(
        crate::horizon::interaction_result(1),
        InteractionResult::Success
    );
    assert_eq!(
        crate::horizon::interaction_result(2),
        InteractionResult::SuccessServer
    );
    assert_eq!(
        crate::horizon::interaction_result(3),
        InteractionResult::Consume
    );
    assert_eq!(
        crate::horizon::interaction_result(4),
        InteractionResult::Fail
    );
    assert_eq!(
        crate::horizon::interaction_result(5),
        InteractionResult::TryWithEmptyHand
    );
}

#[test]
fn a_pass_code_leaves_the_click_going() {
    let mut result = InteractionResult::Pass;

    assert_eq!(
        crate::horizon::apply_click_result(&mut result, 0),
        Flow::Continue
    );
    assert_eq!(result, InteractionResult::Pass);
}

#[test]
fn a_success_code_cancels_the_click_with_that_result() {
    let mut result = InteractionResult::Pass;

    assert_eq!(
        crate::horizon::apply_click_result(&mut result, 1),
        Flow::Cancel
    );
    assert_eq!(result, InteractionResult::Success);
}
