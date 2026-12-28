"""No real devices, windows or keyboard events."""

import unittest
from unittest.mock import Mock, call, patch

import mx3 as m


class TestMouse(unittest.TestCase):
    def setUp(self):
        self.b = m.Buttons()
        self.key = self.enterContext(patch.object(m, "key"))
        self.pressed = self.enterContext(patch.object(m, "pressed", return_value=False))
        self.enterContext(patch.object(m.time, "sleep"))

    def test_single(self):
        self.b.step(0, {m.TOP})
        self.b.step(0.1, set())
        self.b.step(0.45)
        self.key.assert_not_called()
        self.b.step(0.47)
        self.assertEqual(self.key.call_args_list, [call(m.ENTER), call(m.ENTER, True)])

    def test_double(self):
        for i in (0, 0.2):
            self.b.step(i, {m.TOP})
            self.b.step(i + 0.1, set())
        self.b.step(1)
        self.assertEqual(self.key.call_args_list, [call(m.ESC), call(m.ESC, True)])

    def test_hold(self):
        self.b.step(0, {m.TOP})
        self.b.step(0.30)
        self.b.step(0.51, set())
        self.assertEqual(
            self.key.call_args_list,
            [call(m.CTRL), call(m.ALT), call(m.ALT, True), call(m.CTRL, True)],
        )

    def test_held_modifier(self):
        self.pressed.side_effect = lambda k: k == m.CTRL
        self.b.step(0, {m.TOP})
        self.b.step(0.4)
        self.b.release()
        self.assertEqual(self.key.call_args_list, [call(m.ALT), call(m.ALT, True)])

    def test_thumb(self):
        self.b.step(0, {m.THUMB})
        self.assertFalse(self.b.step(0.8, set()))
        self.b.step(1, {m.THUMB})
        self.assertTrue(self.b.step(1.79, set()))
        self.key.assert_not_called()

    def test_target(self):
        d = {
            "vendor_id": 0x046D,
            "product_id": 0xB023,
            "usage_page": 0xFF43,
            "path": b"mouse",
        }
        self.assertIsNone(m.target([dict(d, product_id=0)]))
        self.assertEqual(m.target([d]), b"mouse")
        with self.assertRaises(SystemExit):
            m.target([d, d])

    def test_wrong_host(self):
        with (
            patch.object(
                m,
                "request",
                side_effect=[bytes([v]) for v in (9, 10, 13)] + [bytes([3, 1])],
            ),
            patch.object(m, "send") as send,
        ):
            with self.assertRaises(SystemExit):
                m.session(Mock(), Mock())
            send.assert_not_called()

    def test_session(self):
        d = Mock()
        d.write.return_value = 20

        def packet(f, fn, *data):
            return bytes([17, 255, f, fn, *data]).ljust(20, b"\0")

        d.read.side_effect = [packet(0, 11, f) for f in (9, 10, 13)] + [
            packet(10, 11, 3, 0),
            packet(13, 11, 1, 10),
            packet(9, 43, 0, m.THUMB, 0),
            packet(9, 43, 0, m.TOP, 0),
            packet(9, 59),
            packet(9, 43, 0, m.THUMB, 1),
            packet(9, 59),
            packet(9, 43, 0, m.TOP, 1),
            packet(13, 27),
            packet(13, 11, 2, 255),
            packet(9, 0, 0, m.THUMB),
            packet(9, 0),
            KeyboardInterrupt(),
        ]
        with self.assertRaises(KeyboardInterrupt):
            m.session(d, Mock())
        d.write.assert_any_call(packet(10, 27, 1))
        d.write.assert_any_call(packet(9, 59, 0, m.TOP, 2))
        d.write.assert_any_call(packet(9, 59, 0, m.THUMB, 2))
        d.write.assert_any_call(packet(13, 27, 1, 10))


if __name__ == "__main__":
    unittest.main()
