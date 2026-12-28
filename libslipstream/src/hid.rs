//! Decodes `hidSendReport`s against the descriptors in `/info`'s `hidDevices` into Android key
//! events. Touch is handled elsewhere.

use std::collections::HashMap;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct KeyEvent {
    pub code: u32,
    pub down: bool,
}

/// Android `KeyEvent` codes.
mod key {
    pub const HOME: u32 = 3;
    pub const BACK: u32 = 4;
    pub const ENDCALL: u32 = 6;
    pub const DPAD_UP: u32 = 19;
    pub const DPAD_DOWN: u32 = 20;
    pub const DPAD_LEFT: u32 = 21;
    pub const DPAD_RIGHT: u32 = 22;
    pub const DPAD_CENTER: u32 = 23;
    pub const HEADSETHOOK: u32 = 79;
    pub const MEDIA_PLAY_PAUSE: u32 = 85;
    pub const MEDIA_STOP: u32 = 86;
    pub const MEDIA_NEXT: u32 = 87;
    pub const MEDIA_PREVIOUS: u32 = 88;
    pub const MEDIA_PLAY: u32 = 126;
    pub const MEDIA_PAUSE: u32 = 127;
    /// Opens the assistant past the profile's mapping.
    pub const ASSIST: u32 = 219;
    pub const VOICE_ASSIST: u32 = 231;
}

/// For `requestSiri`, which arrives as a command.
pub fn voice_assist(down: bool) -> KeyEvent {
    KeyEvent { code: key::VOICE_ASSIST, down }
}

pub fn assist(down: bool) -> KeyEvent {
    KeyEvent { code: key::ASSIST, down }
}

fn key_for(page: u16, usage: u16) -> Option<u32> {
    Some(match (page, usage) {
        // A knob's press.
        (0x09, 1) => key::DPAD_CENTER,
        (0x01, 0x90) => key::DPAD_UP,
        (0x01, 0x91) => key::DPAD_DOWN,
        (0x01, 0x92) => key::DPAD_RIGHT,
        (0x01, 0x93) => key::DPAD_LEFT,
        (0x0c, 0x223) => key::HOME,
        (0x0c, 0x224) => key::BACK,
        (0x0c, 0xb0) => key::MEDIA_PLAY,
        (0x0c, 0xb1) => key::MEDIA_PAUSE,
        (0x0c, 0xb5) => key::MEDIA_NEXT,
        (0x0c, 0xb6) => key::MEDIA_PREVIOUS,
        (0x0c, 0xb7) => key::MEDIA_STOP,
        (0x0c, 0xcd) => key::MEDIA_PLAY_PAUSE,
        (0x0b, 0x20) => key::HEADSETHOOK,
        (0x0b, 0x26) => key::ENDCALL,
        _ => return None,
    })
}

#[derive(Debug, Clone, PartialEq)]
struct Field {
    page: u16,
    usage: u16,
    bit: usize,
    size: usize,
    relative: bool,
    /// Its lowest value; negative makes it signed.
    min: i32,
}

#[derive(Debug, Clone)]
pub struct Device {
    pub name: String,
    fields: Vec<Field>,
    /// Previous values, for edge detection.
    last: Vec<i32>,
}

impl Device {
    /// None when no field maps to a key.
    pub fn new(name: &str, descriptor: &[u8]) -> Option<Device> {
        let fields: Vec<Field> = parse_descriptor(descriptor)
            .into_iter()
            .filter(|f| key_for(f.page, f.usage).is_some() || is_dial(f) || stick_keys(f).is_some())
            .collect();
        if fields.is_empty() {
            return None;
        }
        Some(Device {
            name: name.to_string(),
            last: vec![0; fields.len()],
            fields,
        })
    }

    /// Every key code [`Device::decode`] can give.
    pub fn codes(&self) -> impl Iterator<Item = u32> + '_ {
        self.fields.iter().flat_map(|f| {
            if is_dial(f) {
                vec![key::DPAD_UP, key::DPAD_DOWN]
            } else if let Some(keys) = stick_keys(f) {
                keys.to_vec()
            } else {
                key_for(f.page, f.usage).into_iter().collect()
            }
        })
    }

    /// A dial movement is one step whatever its size: some d-pads send each press as ±127.
    pub fn decode(&mut self, report: &[u8]) -> Vec<KeyEvent> {
        let mut events = Vec::new();
        for (i, field) in self.fields.iter().enumerate() {
            let value = read(report, field);
            if is_dial(field) {
                if value != 0 {
                    let code = if value > 0 { key::DPAD_DOWN } else { key::DPAD_UP };
                    events.push(KeyEvent { code, down: true });
                    events.push(KeyEvent { code, down: false });
                }
            } else if let Some(keys) = stick_keys(field) {
                let (was, is) = (tilt(field, self.last[i]), tilt(field, value));
                if was != is {
                    events.extend(was.map(|way| KeyEvent { code: keys[way], down: false }));
                    events.extend(is.map(|way| KeyEvent { code: keys[way], down: true }));
                }
            } else if let Some(code) = key_for(field.page, field.usage) {
                let (was, is) = (self.last[i] != 0, value != 0);
                if was != is {
                    events.push(KeyEvent { code, down: is });
                }
            }
            self.last[i] = value;
        }
        events
    }
}

fn is_dial(field: &Field) -> bool {
    field.page == 0x01 && matches!(field.usage, 0x37 | 0x38) && field.relative
}

/// A stick axis's keys, negative first; a touchscreen's axes are unsigned.
fn stick_keys(field: &Field) -> Option<[u32; 2]> {
    if field.relative || field.min >= 0 {
        return None;
    }
    match (field.page, field.usage) {
        (0x01, 0x30) => Some([key::DPAD_LEFT, key::DPAD_RIGHT]),
        (0x01, 0x31) => Some([key::DPAD_UP, key::DPAD_DOWN]),
        _ => None,
    }
}

/// Which of its [`stick_keys`] a stick at `value` holds, from halfway out.
fn tilt(field: &Field, value: i32) -> Option<usize> {
    let held = i64::from(value).abs() * 2 >= i64::from(field.min).abs();
    held.then_some(usize::from(value > 0))
}

/// Keyed by the `uuid` reports carry.
pub fn devices<'a>(
    declared: impl IntoIterator<Item = (&'a str, &'a str, &'a [u8])>,
) -> HashMap<String, Device> {
    declared
        .into_iter()
        .filter_map(|(uuid, name, descriptor)| {
            Device::new(name, descriptor).map(|d| (uuid.to_string(), d))
        })
        .collect()
}

fn read(report: &[u8], field: &Field) -> i32 {
    let mut value: u32 = 0;
    for i in 0..field.size.min(32) {
        let bit = field.bit + i;
        let Some(byte) = report.get(bit / 8) else { break };
        if byte >> (bit % 8) & 1 != 0 {
            value |= 1 << i;
        }
    }
    if field.min < 0 && field.size > 0 && field.size < 32 && value >> (field.size - 1) & 1 != 0 {
        (value | !0u32 << field.size) as i32
    } else {
        value as i32
    }
}

/// Input fields in report order. Handles only the items buttons, consumer keys, dials and sticks use.
fn parse_descriptor(descriptor: &[u8]) -> Vec<Field> {
    let mut fields = Vec::new();
    let (mut page, mut logical_min, mut size, mut count) = (0u16, 0i32, 0usize, 0usize);
    let mut usages: Vec<(u16, u16)> = Vec::new();
    let mut usage_range: Option<(u32, u32)> = None;
    let mut bit = 0usize;
    let mut i = 0;
    while i < descriptor.len() {
        let prefix = descriptor[i];
        let len = match prefix & 3 {
            3 => 4,
            n => n as usize,
        };
        let data = descriptor.get(i + 1..i + 1 + len).unwrap_or(&[]);
        i += 1 + len;
        let unsigned = data.iter().rev().fold(0u32, |v, b| v << 8 | *b as u32);
        let signed = match *data {
            [b] => b as i8 as i32,
            [lo, hi] => i16::from_le_bytes([lo, hi]) as i32,
            [_, _, _, _] => unsigned as i32,
            _ => 0,
        };
        match (prefix >> 2 & 3, prefix >> 4) {
            (1, 0) => page = unsigned as u16,
            (1, 1) => logical_min = signed,
            (1, 7) => size = unsigned as usize,
            (1, 9) => count = unsigned as usize,
            // A 4-byte usage carries its own page.
            (2, 0) if len == 4 => usages.push(((unsigned >> 16) as u16, unsigned as u16)),
            (2, 0) => usages.push((page, unsigned as u16)),
            (2, 1) => usage_range = Some((unsigned, usage_range.map_or(unsigned, |r| r.1))),
            (2, 2) => usage_range = Some((usage_range.map_or(unsigned, |r| r.0), unsigned)),
            // Input.
            (0, 8) => {
                let constant = unsigned & 1 != 0;
                let relative = unsigned & 4 != 0;
                if let Some((min, max)) = usage_range.take() {
                    usages.extend((min..=max).map(|u| (page, u as u16)));
                }
                for n in 0..count {
                    if !constant {
                        let (field_page, usage) = usages
                            .get(n)
                            .or(usages.last())
                            .copied()
                            .unwrap_or((page, 0));
                        fields.push(Field {
                            page: field_page,
                            usage,
                            bit,
                            size,
                            relative,
                            min: logical_min,
                        });
                    }
                    bit += size;
                }
                usages.clear();
            }
            (0, _) => {
                usages.clear();
                usage_range = None;
            }
            _ => {}
        }
    }
    fields
}

#[cfg(test)]
mod tests {
    use super::*;

    /// CFMOTO "Knob & Buttons".
    const KNOB: &[u8] = &[
        0x05, 0x01, 0x09, 0x08, 0xa1, 0x01, 0x05, 0x09, 0x09, 0x01, 0x15, 0x00, 0x25, 0x01, 0x75,
        0x01, 0x95, 0x01, 0x81, 0x02, 0x05, 0x0c, 0x0a, 0x24, 0x02, 0x95, 0x01, 0x81, 0x02, 0x95,
        0x06, 0x81, 0x01, 0x05, 0x01, 0x09, 0x37, 0x15, 0x81, 0x25, 0x7f, 0x75, 0x08, 0x95, 0x01,
        0x81, 0x06, 0xc0,
    ];
    /// The AUTO BOX's "Knob & Buttons": select, home and back, a stick, then a dial.
    const STICK: &[u8] = &[
        0x05, 0x01, 0x09, 0x08, 0xa1, 0x01, 0x05, 0x09, 0x09, 0x01, 0x15, 0x00, 0x25, 0x01, 0x75,
        0x01, 0x95, 0x01, 0x81, 0x02, 0x05, 0x0c, 0x0a, 0x23, 0x02, 0x0a, 0x24, 0x02, 0x95, 0x02,
        0x81, 0x02, 0x95, 0x05, 0x81, 0x01, 0x05, 0x01, 0x09, 0x01, 0xa1, 0x00, 0x09, 0x30, 0x09,
        0x31, 0x15, 0x81, 0x25, 0x7f, 0x75, 0x08, 0x95, 0x02, 0x81, 0x02, 0xc0, 0x09, 0x38, 0x15,
        0x81, 0x25, 0x7f, 0x75, 0x08, 0x95, 0x01, 0x81, 0x06, 0xc0,
    ];
    /// CFMOTO "Media Buttons".
    const MEDIA: &[u8] = &[
        0x05, 0x0c, 0x09, 0x01, 0xa1, 0x01, 0x15, 0x00, 0x25, 0x01, 0x09, 0xb0, 0x09, 0xb1, 0x09,
        0xb5, 0x09, 0xb6, 0x09, 0xcd, 0x95, 0x05, 0x75, 0x01, 0x81, 0x02, 0x95, 0x03, 0x75, 0x01,
        0x81, 0x01, 0xc0,
    ];
    const TOUCH: &[u8] = &[
        0x05, 0x0d, 0x09, 0x04, 0xa1, 0x01, 0x05, 0x0d, 0x09, 0x22, 0xa1, 0x02, 0x05, 0x0d, 0x09,
        0x33, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x01, 0x81, 0x02, 0x75, 0x07, 0x95, 0x01,
        0x81, 0x01, 0x05, 0x01, 0x09, 0x30, 0x15, 0x00, 0x26, 0x20, 0x03, 0x75, 0x10, 0x95, 0x01,
        0x81, 0x02, 0x09, 0x31, 0x15, 0x00, 0x26, 0x00, 0x05, 0x75, 0x10, 0x95, 0x01, 0x81, 0x02,
        0xc0, 0xc0,
    ];

    #[test]
    fn touchscreen_has_no_keys() {
        assert!(Device::new("Touch Screen", TOUCH).is_none());
    }

    #[test]
    fn a_device_lists_the_keys_it_can_send() {
        let knob = Device::new("Knob & Buttons", KNOB).unwrap();
        assert_eq!(
            knob.codes().collect::<Vec<_>>(),
            vec![key::DPAD_CENTER, key::BACK, key::DPAD_UP, key::DPAD_DOWN]
        );
    }

    #[test]
    fn knob_press_and_back_go_down_and_up() {
        let mut knob = Device::new("Knob & Buttons", KNOB).unwrap();
        assert_eq!(knob.decode(&[0b01, 0]), vec![KeyEvent { code: key::DPAD_CENTER, down: true }]);
        assert_eq!(knob.decode(&[0b00, 0]), vec![KeyEvent { code: key::DPAD_CENTER, down: false }]);
        assert_eq!(knob.decode(&[0b10, 0]), vec![KeyEvent { code: key::BACK, down: true }]);
    }

    #[test]
    fn dial_steps_once_either_way() {
        let mut knob = Device::new("Knob & Buttons", KNOB).unwrap();
        assert_eq!(
            knob.decode(&[0, 127]),
            vec![
                KeyEvent { code: key::DPAD_DOWN, down: true },
                KeyEvent { code: key::DPAD_DOWN, down: false },
            ]
        );
        assert_eq!(knob.decode(&[0, 0]), vec![]);
        assert_eq!(
            knob.decode(&[0, 129]),
            vec![
                KeyEvent { code: key::DPAD_UP, down: true },
                KeyEvent { code: key::DPAD_UP, down: false },
            ]
        );
    }

    #[test]
    fn a_stick_holds_an_arrow_until_it_leaves_it() {
        let mut stick = Device::new("Knob & Buttons", STICK).unwrap();
        assert_eq!(
            stick.codes().collect::<Vec<_>>(),
            vec![
                key::DPAD_CENTER,
                key::HOME,
                key::BACK,
                key::DPAD_LEFT,
                key::DPAD_RIGHT,
                key::DPAD_UP,
                key::DPAD_DOWN,
                key::DPAD_UP,
                key::DPAD_DOWN,
            ]
        );
        assert_eq!(stick.decode(&[0, 20, 0, 0]), vec![]);
        assert_eq!(
            stick.decode(&[0, 127, 0, 0]),
            vec![KeyEvent { code: key::DPAD_RIGHT, down: true }]
        );
        assert_eq!(stick.decode(&[0, 127, 0, 0]), vec![]);
        assert_eq!(
            stick.decode(&[0, 129, 0, 0]),
            vec![
                KeyEvent { code: key::DPAD_RIGHT, down: false },
                KeyEvent { code: key::DPAD_LEFT, down: true },
            ]
        );
        assert_eq!(
            stick.decode(&[0, 0, 129, 0]),
            vec![
                KeyEvent { code: key::DPAD_LEFT, down: false },
                KeyEvent { code: key::DPAD_UP, down: true },
            ]
        );
        assert_eq!(
            stick.decode(&[0, 0, 0, 0]),
            vec![KeyEvent { code: key::DPAD_UP, down: false }]
        );
    }

    #[test]
    fn media_keys_by_bit() {
        let mut media = Device::new("Media Buttons", MEDIA).unwrap();
        assert_eq!(media.decode(&[0b100]), vec![KeyEvent { code: key::MEDIA_NEXT, down: true }]);
        assert_eq!(media.decode(&[0]), vec![KeyEvent { code: key::MEDIA_NEXT, down: false }]);
    }
}
