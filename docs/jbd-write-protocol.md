# JBD write protocol (for the internal factory app)

Decoded from the JBD app "Xiaoxiang" v2.0.1 (`com.jiabaida.xiaoxiangcloud`, a uni-app; the BLE code is the
`@jiabaida/tools` module inside `assets/apps/__UNI__…/www/app-service.js`). Nothing here has been tried on our
board yet. Confirm every command with one HCI snoop log and a read-back before writing to a real pack.

**The customer app (AEtools) never uses anything in this file.** It stays read-only (see CLAUDE.md).

## Frames

Same framing and checksum as the read requests: checksum = `0x10000 − sum(bytes from register/command to last data byte)`, 16-bit big-endian.

| Step | Bytes | Notes |
|---|---|---|
| Probe chip type | `DD A5 00 00 00 00 77` | Reply byte 5 = chip type. `0` → old protocol (registers below). Non-zero → new protocol. |
| Enter settings ("factory") mode | `DD 5A 00 02 56 78 FF 30 77` | Reply status (byte 2) must be `00`. |
| Read a setting, old protocol | `DD A5 <reg> 00 <chk> 77` | Only valid inside factory mode. Reply `DD <reg> 00 <len> <data> <chk> 77`. |
| Write a setting, old protocol | `DD 5A <reg> 02 <hi> <lo> <chk> 77` | Reply `DD <reg> <status> …`; status `00` = accepted. |
| Read, new protocol | `DD A5 FA 03 <addrHi> <addrLo> <count> <chk> 77` | `count` = number of 16-bit registers. |
| Write, new protocol | `DD 5A FA <len> <addrHi> <addrLo> <count> <data…> <chk> 77` | |
| Exit **and save** | `DD 5A 01 02 28 28 FF AD 77` | Only this makes the new values permanent. |
| Exit **without saving** | `DD 5A 01 02 00 00 FF FD 77` | Use on any failure. |

### Confirmed on the real board (HCI snoop log, 2026-10-27, pack "Test-60V32Ah-bbsr", SP17S005)

- Chip-type probe reply `DD 00 00 02 00 01 FF FD 77`: type `01`, so this board uses the **new protocol**.
- New-protocol reads work **without** entering settings mode, e.g. `DD A5 FA 03 00 10 08 FE EB 77` reads 8 registers
  from address 16 (pack and cell voltage limits). The checksum covers `FA` through the last data byte.
- Write as the JBD app sends it, cell OV delay to 3 s:
  `DD 5A 00 02 56 78 FF 30 77` → `DD 5A FA 05 00 33 01 00 03 FE CA 77` → `DD 5A 01 02 28 28 FF AD 77`.
  Replies: `DD 00 00 00 00 00 77`, `DD FA 00 00 00 00 77`, `DD 01 00 00 00 00 77` (status `00`, zero length).
  The JBD app wraps every single write in its own enter/save. Several writes between one enter and one save is
  what its own batch function does too.
- Delays are **one register each** on this protocol, not packed: 48 pack UV, 49 pack OV, 50 cell UV,
  51 cell OV (51 confirmed: changing the cell overvoltage delay wrote address `0x33`).
- Function bits (address 29): `0x0006` = static balance, `0x000E` = charge balance. So bit 3 (`0x08`) is
  charge balance, bit 2 (`0x04`) balance on, bit 1 (`0x02`) load detect. Change only bit 3 (read-modify-write).
  Not seen on a board yet: the JBD app v2.0.1 decodes the word low bit first in the order switch (bit 0),
  load detect, balance, balance mode, LED, LED count, RTC (bit 6), FCC (bit 7), charge handshake, GPS,
  buzzer (`fd()` and the `ld` list in its `BaseParamProtocol`). The DB20SA02 profile clears bit 0 and sets bit 6.
- NTC enable bits (address 30) read `0x0007`: three sensors enabled.
- Second real-board log (2026-10-28, factory app): every read group of the JBD app is answered (0–1, 2–3, 8–15,
  16–23, 24–25, 26–27, 29–30, 31, 34–37, 38–39, 40–43, 44–47, 48–51, 52–55, 106–111) except 202–203. The values
  decode sensibly with the encodings below (e.g. temperatures 65 / 55 / −30 / −25 °C, discharge OC 60 A as `E8 90`,
  SOC 100 % 4.100 V), which supports the encodings of the settings the first capture didn't touch.
- The JBD app also sends `FF AA 19 01 01 1B` (module info) and `FF AA 06 00 06` (module name) on connect. These go
  to the Bluetooth module, not the BMS; the factory app does not need them.

The JBD app sends "exit and save" even after a failed write, so a half-applied preset gets saved. Our app must
exit **without** saving on any error, then report what failed.

## Settings on the 60V card (SP17S005 Rev 4.0)

Old-protocol register / new-protocol address. Values are unsigned 16-bit big-endian unless noted.

| Card item | Old reg | New addr | Encoding |
|---|---|---|---|
| Design capacity | 0x10 | 0 | 10 mAh |
| Cycle capacity | 0x11 | 1 | 10 mAh |
| AveFullVolt | 0x12 | 2 | mV |
| AveEmptyVolt | 0x13 | 3 | mV |
| Charge high temp protect / recover | 0x18 / 0x19 | 8 / 9 | 0.1 K (`2731 + 10 × °C`) |
| Charge low temp protect / recover | 0x1A / 0x1B | 10 / 11 | 0.1 K |
| Discharge high temp protect / recover | 0x1C / 0x1D | 12 / 13 | 0.1 K |
| Discharge low temp protect / recover | 0x1E / 0x1F | 14 / 15 | 0.1 K |
| PackVoltHigh protect / recover | 0x20 / 0x21 | 16 / 17 | 10 mV |
| PackVoltLow protect / recover | 0x22 / 0x23 | 18 / 19 | 10 mV |
| CellHighVolt protect / recover | 0x24 / 0x25 | 20 / 21 | mV |
| CellLowVolt protect / recover | 0x26 / 0x27 | 22 / 23 | mV |
| Charge over current | 0x28 | 24 | 10 mA |
| Discharge over current | 0x29 | 25 | 10 mA, stored negative: `0x10000 − A × 100` |
| Balance voltage | 0x2A | 26 | mV |
| Balance accuracy | 0x2B | 27 | mV |
| Function bits (balance on, charge balance…) | 0x2D | 29 | bit flags, read-modify-write only |
| NTC enable bits | 0x2E | 30 | bit flags, read-modify-write only |
| Cell count | 0x2F | 31 | read only for us (verify = 16) |
| SOC 80 / 60 / 40 / 20 % | 0x32–0x35 | 34–37 | mV |
| HwCellHighVolt / HwCellLowVolt | 0x36 / 0x37 | 38 / 39 | mV |
| Level2 overcurrent + delay | 0x38 | 40 | board gear, bit-packed. **Never write** |
| Short circuit + delay | 0x39 | 43 | board gear. **Never write** |
| Charge temp delays (low, high) | 0x3A | 44 / 45 | old: two 1-byte values in one register (s) |
| Discharge temp delays (low, high) | 0x3B | 46 / 47 | old: packed as above |
| Pack voltage delays (low, high) | 0x3C | 48 / 49 | old: packed as above |
| Cell voltage delays (low, high) | 0x3D | 50 / 51 | old: packed as above |
| Charge OC delay, release delay | 0x3E | 52 / 53 | old: packed as above |
| Discharge OC delay, release delay | 0x3F | 54 / 55 | old: packed as above |
| SOC 90 / 70 / 50 / 30 / 10 % | 0x42–0x46 | 106–110 | mV |
| SOC 100 % | 0x47 | 111 | mV |
| MOS high temperature | (unclear) | 202 / 203 | 0.1 K. **The SP17S005 refuses reading 202–203 (status 82, 2026-10-28)**, and the JBD app shows no MOS temperature setting for it anywhere (owner, 2026-10-28): this board doesn't have one, so the factory app neither reads nor writes it |

The packed delays only apply to old-protocol boards. If one is ever added, confirm their byte order with a
capture first (the app's parser reads byte 0 as the first value, byte 1 as the second).

"Battery type" is not a stored setting. The JBD app shows LFP when CellHighVolt is below 4.000 V and NMC
otherwise, so the card's CellHighVolt values make it read NMC.

## Binding and password

- **Binding is an account record on JBD's server**, not a setting on the pack. Binding calls
  `POST /server/device/bind?deviceAddr=<MAC>&customerCode=…`, unbinding `/server/device/unBind`. No Bluetooth
  command is sent. Before opening its parameter screen, the JBD app asks `/server/device/permission?macAddr=…`
  and only allows changes when `permissions.paramSet` is true. So binding blocks other **JBD app** users only.
  It cannot change or reset anything stored on the BMS, and the BMS itself does not refuse writes from other
  apps (ours included) because of it.
- **Module key / password**: some newer JBD Bluetooth modules can store a key or a 6-character password
  (commands starting `FF AA`, e.g. `FF AA 16` write password, `FF AA 21`/`22` verify/enable key). The module then
  checks it, so that lock would apply to every app. On the SP17S005 capture the module did not answer the
  `FF AA 19` capability query, which fits the owner's finding that this model has no password. Treat this
  model as having no on-pack lock.

The factory app can therefore write to an SP17S005 whether or not it is bound. The settings stay until
something writes them again; binding only stops other people from doing that with the JBD app.

## DB20SA02 capture (2026-12-20)

HCI snoop log of the JBD app v2.0.1 on a new DB20SA02 (board string `DB20SA02L2050A`, module name
`512-260709-034419`), 19:45–19:48 IST. Owner's raw files: `~/Desktop/DB_app_raw/`.

- Chip-type probe `DD A5 00 00 00 00 77` → `DD 00 00 02 00 01 FF FD 77`: chip type 1 (new protocol), as on the SP17S005.
- Register 0x05 → `DD 05 00 0E 44 42 32 30 53 41 30 32 4C 32 30 35 30 41 FC C0 77` = `DB20SA02L2050A`.
- Settings mode, writes and save use exactly the SP17S005's frames (`DD 5A 00 02 56 78 FF 30 77`,
  `DD 5A FA 05 <addr> 01 <value> <chk> 77`, `DD 5A 01 02 28 28 FF AD 77`), with the same replies. No password
  was asked for or needed.
- As it arrived: function bits `0x0007` (switch on, load detect, balance on, static balance, RTC off), cell high
  3.750 V (address 20), hardware cell low 2.000 V (address 39), design capacity 50.00 Ah (address 0).
- Reads the JBD app made, all answered: 0, 20, 29, 39 (one register each), 16–23 (8), 48–51 (4), 38–39 (2).
  Only the Voltage page was opened, so the other read groups weren't exercised.
- Writes, all accepted and saved: 19:46:24 JBD's own NMC defaults in one batch (20–23, 16–19, 26, 2, 3, 38, 39,
  SOC table 111/106/34/107/35/108/36/109/37/110: cell 4.25 / 4.15 / 2.80 / 3.00 V, pack 68.00 / 66.40 / 44.80 /
  48.00 V, balance 3.90 V, hardware 4.35 / 2.50 V), the JBD quick setting or "Switch to NMC"; 19:46:45 capacity
  32 Ah: address 0 = 3200, 155 = 0, 1 = 2560 (80 %), 112 = 3200, 156 = 0; 19:47:27 and 19:47:53 the owner's
  test, cell high delay (address 51) 3 s then 2 s, read back as such.
- Addresses the factory app doesn't use: 112 is "full capacity" and 155 / 156 the high words of design and full
  capacity (the JBD app's `fullCap`, `normCapHigh`, `fullCapHigh`). When design capacity is set, the JBD app
  writes cycle capacity = 80 % of it and full capacity = it.
- Register 0x06 (the clock) was asked four times and never answered, possibly because RTC was off.
- The module answered the `FF AA 19` capability query (`FF AA 19 05 00 04 00 01 00 23`), which the SP17S005's
  didn't, so this module can probably hold a password or key. None was set on the new board.
- BMS clock (from the JBD app v2.0.1, `synchronizationBMSRTC`): on connect it reads register 0x06; if the board
  answers with 6 BCD bytes (seconds, minutes, hours, day, month, year − 2000) and that is 30 minutes or more off
  the phone, it writes `DD 5A E3 07 06 <s> <m> <0x80|h> <d> <M> <y> <chk> 77` (BCD), or `DD 5A E3 04 <unix time>`
  on modules that report timestamp support (`FF AA 19` status bits 4–7). The DB20SA02's module reports none
  (`FF AA 19` status `00`: no key, no password, no timestamp). There is no date/time option in its pages.
- First real pack (owner, 2026-12-20/21): the factory app's write and read-back passed, the JBD app's pages matched
  the card (Function: Switch off, RTC on), and the settings survived a power-cycle.
