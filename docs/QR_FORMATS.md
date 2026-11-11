# Payload formats
- Website: `https://…` (http/https only; bare hosts get https://).
- Text: raw UTF-8, max 2000 chars.
- Wi-Fi: `WIFI:T:<WPA|WEP|nopass>;S:<ssid>;P:<password>;H:true;;` with `\ ; , : "` escaped. Hex-looking values are NOT quoted (maximum reader compatibility). WPA 8–63 chars (or 64 hex), WEP 5/13 chars or 10/26 hex.
- Contact: vCard 3.0 (`N`, `FN`, `ORG`, `TEL;TYPE=CELL`, `EMAIL`, `URL`, `ADR;TYPE=WORK`), CRLF, `\ ; , newline` escaped, folded at 75 octets.
- Phone: `tel:+<digits>` (3–15 digits).
- Email: `mailto:addr?subject=…&body=…` (RFC 3986 percent-encoding). MATMSG is read but not generated.
- Location: `geo:<lat>,<lon>` (6 decimals max), ranges validated.
- Event: iCalendar `VCALENDAR/VEVENT` with UID, DTSTAMP (UTC), DTSTART/DTEND as floating local time, or all-day DATE values (exclusive DTEND), text escaped.
- Payment: `upi://pay?pa=<vpa>&pn=<name>[&am=<amount>&cu=INR][&tn=<note>]`. VPA local part >= 2 chars. Only creates a request; never starts a payment.
QR: ZXing encoder, UTF-8, versions auto, EC L/M/Q/H. Barcodes: ZXing writers (+8 module quiet zone on each side added by QR Studio because ZXing's UPC-E margin is too small for readers). Limits: Code 128 printable ASCII <= 80; Code 39 standard set <= 80; ITF even digits <= 80.
