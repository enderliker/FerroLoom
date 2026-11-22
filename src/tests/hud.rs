#[test]
fn the_java_draw_ops_decode_into_text_and_fill_writes() {
    let ops = crate::horizon::decode_hud_ops(
        "FILL\t2\t3\t10\t5\t2164195328\nTEXT\t4\t5\t4294967295\tfalse\thi\n",
    );

    assert_eq!(ops.len(), 2);
    match &ops[0] {
        crate::bridge::writes::WriteOp::HudFill { rect, argb } => {
            assert_eq!(*rect, [2.0, 3.0, 10.0, 5.0]);
            assert_eq!(*argb, 0x80FF_0000);
        }
        _ => panic!("expected a fill"),
    }
    match &ops[1] {
        crate::bridge::writes::WriteOp::HudText {
            text,
            x,
            y,
            argb,
            shadow,
        } => {
            assert_eq!(text, "hi");
            assert_eq!((*x, *y), (4.0, 5.0));
            assert_eq!(*argb, 0xFFFF_FFFF);
            assert!(!shadow);
        }
        _ => panic!("expected text"),
    }
}

#[test]
fn a_gradient_and_a_shadowed_line_decode_too() {
    let ops = crate::horizon::decode_hud_ops(
        "GRADIENT\t0\t0\t4\t6\t4278190080\t0\nTEXT\t1\t2\t255\ttrue\tx\n",
    );

    assert_eq!(ops.len(), 2);
    match &ops[0] {
        crate::bridge::writes::WriteOp::HudFillGradient { rect, top, bottom } => {
            assert_eq!(*rect, [0.0, 0.0, 4.0, 6.0]);
            assert_eq!(*top, 0xFF00_0000);
            assert_eq!(*bottom, 0);
        }
        _ => panic!("expected a gradient"),
    }
    match &ops[1] {
        crate::bridge::writes::WriteOp::HudText { shadow, .. } => assert!(*shadow),
        _ => panic!("expected text"),
    }
}
