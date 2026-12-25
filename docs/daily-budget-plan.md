# แผนพัฒนา: งบรายวันเพื่อเก็บเงิน + มาตรฐานความปลอดภัย

แอป **บันทึกรายจ่าย** (`com.nwx.expensetracker`) · ร่างแผน 3 ธ.ค. 2569

## สถานะ (อัปเดต 25 ธ.ค. 2569)

รวมเข้า branch หลักแล้ว (25 ธ.ค. 2569) ทุกครั้งที่ push เข้า branch หลัก CI ทดสอบแล้วปล่อยเป็นเวอร์ชันใหม่ที่หน้า Releases
จึงควรทำงานชิ้นต่อไปบน branch แยกแล้วค่อยรวม

| เฟส | สถานะ |
|---|---|
| 0 เตรียม | ✅ migration framework + test · ✅ ปัก Actions ด้วย SHA · ✅ verification metadata (เฉพาะไลบรารีจาก JitPack ดูหัวข้อ 4.4) · ✅ Dependabot · ✅ ตรวจ APK ใน CI · ✅ ใช้คีย์เซ็นจริงเฉพาะขั้นปล่อยเวอร์ชัน · ⏳ เจ้าของ repo ต้องทำเอง: ย้าย secret เข้า environment `release` (README) และลงทะเบียนนักพัฒนา (หัวข้อ 6) |
| 1 งบรายวัน | ✅ ครบ: `DailyBudget.kt` + test · schema v2 · หน้าตั้งแผน · การ์ด "วันนี้ใช้ได้อีก" · บิล · เงินเข้า · เตือนตอนบันทึก · หน้าแผนพร้อมกราฟและรอบที่ผ่านมา |
| 2 ปกป้องข้อมูล | ✅ ครบ: SQLCipher + กุญแจห่อด้วย Keystore · ย้ายฐานข้อมูลเดิม (ตรวจจำนวนแถว, WAL, `sqlite_sequence`) · ปิด backup และ device-transfer · ไฟล์สำรองเข้ารหัส + กู้คืน · ล็อกแอป PIN/ลายนิ้วมือ · ลืม PIN ด้วยรหัสล็อกเครื่อง · ซ่อน Recent apps · ห้ามจับภาพหน้าจอ (เลือกได้) · ถาม PIN ซ้ำก่อนส่งออก/ปิดล็อก/เปลี่ยน PIN/ลบข้อมูล · ลบข้อมูลทั้งหมด · test บน emulator ใน CI · ⏳ ยังไม่ได้ลองบนมือถือจริง (เช็กลิสต์หัวข้อ 5) |
| ปรับปรุงทั้งแอป (ธ.ค. 2569) | ✅ ปิดช่องโหว่ "ลืม PIN" · ✅ อ่านหรือบันทึกไม่สำเร็จแล้วบอกผู้ใช้ ไม่ปิดตัวและไม่ทำข้อมูลหาย · ✅ เครื่องมือและไลบรารีรุ่นปัจจุบัน, targetSdk 37 (Android 17) · ✅ Navigation 3, Material 3 Expressive, หน้าเปิดแอป, ทางลัดบนไอคอน, ปฏิทิน พ.ศ. · ✅ ตัวอักษรใหญ่ โปรแกรมอ่านหน้าจอ แท็บเล็ต · ✅ CI ใช้ APK ตัวจริงบน Android 12, 15 และ 17 ก่อนปล่อย |
| ปรับการออกแบบ (ธ.ค. 2569) | ✅ ใช้เกินงบแล้วการ์ดเป็นสีแดง บอกยอดที่เกินและงบของพรุ่งนี้ · ✅ ช่วงที่ยังไม่จบเทียบกับจำนวนวันเท่ากันของช่วงก่อน · ✅ เลิกปัดหน้าจอเพื่อเปลี่ยนเดือน (เคยลบรายการโดยไม่ตั้งใจ) และเลิกทำการลบได้ใน 10 วินาที · ✅ 3 รายการล่าสุดอยู่ใต้การ์ดแรก · ✅ การ์ดสีเข้มในธีมมืด · ✅ ฟอร์มบันทึก: หมวดหมู่เป็นตารางไอคอน กับวันที่และงบอยู่เหนือแป้นพิมพ์ · ✅ แสดงงบเดียว และใช้คำว่า "งบ" คำเดียว · ✅ เลือกเดือนและปีแบบ พ.ศ. · ✅ ตั้งแผนด้วยยอดที่เหลืออยู่ตอนนี้ได้เลย · ✅ ถามเรื่อง PIN หลังบันทึกครบ 3 รายการ |
| 3 ทำเงินเพิ่ม | ✅ เก็บเงินแบบเดียวกับจ่ายบิล: รายการเงินเก็บหลายรายการ กด "เก็บแล้ว" ยอดรวมทุกรอบ (schema v3, หัวข้อ 2.8) · ✅ โหมด "เก็บเพิ่ม" และสรุปจบรอบ (ทำพร้อมเฟส 1) · ⏳ ยังไม่ทำ: เป้าหมายที่มียอดและกำหนดเวลา, แจ้งเตือน, widget |
| 4 ปล่อย 2.0 | ⏳ ปล่อยให้ดาวน์โหลดด้วยเลข 1.0.x ไปก่อน (ธ.ค. 2569) ข้อในเช็กลิสต์หัวข้อ 5 ที่ test หรือโค้ดยืนยันได้ตรวจแล้ว · ยังไม่ได้ลองบนมือถือจริงครบ 1 รอบเงินเดือน |

ค่าเริ่มต้นที่เลือกไว้ (หัวข้อ 8 ข้อ 1–4 เปลี่ยนได้): รอบรายเดือนตามวันเงินเข้า (เลือกรายสัปดาห์ได้)
และเงินที่เหลือแต่ละวัน "ทบไป" (เลือก "เก็บเพิ่ม" ได้) ล็อกแอปถามครั้งเดียวหลังบันทึกครบ 3 รายการ
("ตั้ง PIN" / "ไว้ทีหลัง") และยังไม่ทำโหมดเข้มงวด ข้อ 5 ยังรอตัดสินใจ ใช้ตอนแจกแอป

สิ่งที่ตัดสินใจระหว่างทำเฟส 2:

- ตอนทำเฟส 2 ปัก SQLCipher ที่ 4.17.0 และ `androidx.biometric` ที่ 1.1.0 เพราะเวอร์ชันใหม่กว่าต้องใช้ Kotlin 2.2 และ compileSdk 36
  อัปเดตทั้งสองตัวแล้วพร้อม Kotlin 2.4, AGP 9.5 และ targetSdk 37 (ธ.ค. 2569)
- กุญแจฐานข้อมูลส่งให้ SQLCipher แบบ raw key (`x'…'`) ไม่ผ่าน PBKDF2 เพราะเป็นค่าสุ่ม 256 บิตอยู่แล้ว เปิดแอปจึงไม่ช้าลง
- ถ้าเข้ารหัสฐานข้อมูลเดิมไม่สำเร็จ แอปใช้ไฟล์เดิมต่อ (ไม่เข้ารหัส) และลองใหม่ตอนเปิดครั้งถัดไป หน้าความปลอดภัยบอกสถานะนี้
- ลืม PIN: ยืนยันด้วยรหัสล็อกหน้าจอของเครื่อง ถ้าเครื่องไม่ได้ตั้งรหัสล็อกไว้ ทางเดียวคือลบข้อมูลทั้งหมดแล้วกู้จากไฟล์สำรอง
  แก้เพิ่ม (ธ.ค. 2569): เดิมหน้ายืนยันของระบบรับลายนิ้วมือใดก็ได้ในเครื่อง และปลดล็อกทันทีก่อนตั้ง PIN ใหม่
  ตอนนี้ Android 11 ขึ้นไปถามเฉพาะรหัสล็อกหน้าจอ (`BiometricPrompt` + `DEVICE_CREDENTIAL`) และแอปเปิดเมื่อบันทึก PIN ใหม่แล้วเท่านั้น
- ถาม PIN ซ้ำเฉพาะเมื่อเปิดล็อกไว้ ส่วนการกู้จากไฟล์สำรองใช้การยืนยัน (บอกวันที่สร้างและจำนวนรายการ) แทนการถาม PIN
- เวลาล็อกอัตโนมัติเลือกได้ ทันที / 1 นาที (ค่าเริ่มต้น) / 5 นาที ถ้าเลือก "ทันที" กลับจากหน้าเลือกไฟล์ก็ต้องใส่ PIN ใหม่
- ผิด PIN 4 ครั้งแรกลองใหม่ได้ทันที จากนั้นรอ 30 วินาที → 1 → 5 → 15 นาที
- Debug build ใช้ `applicationId` ลงท้าย `.debug` เพื่อให้ test บนเครื่องลบข้อมูลได้โดยไม่แตะแอปจริง
- แอปทดลอง (build type `preview`, `applicationId` ลงท้าย `.preview`) ไว้ลองเวอร์ชันใหม่บนมือถือจริงคู่กับแอปเดิม โดยไม่แตะข้อมูลในแอปเดิม (README หัวข้อ "ลองเวอร์ชันใหม่คู่กับแอปเดิม")
- วันเงินเข้าแบบ "ข้าราชการ" รองรับเฉพาะผู้รับเงินเดือนรอบเดียว (ไม่ทำแบบสองรอบและบำนาญ) วันเงินเดือนออก = 3 วันทำการก่อนวันทำการสุดท้ายของเดือน ตรวจกับวันที่กรมบัญชีกลางประกาศของปี 2569 ครบ 12 เดือนและมกราคม 2570
  - วันหยุดชดเชยเลื่อนไปวันทำการถัดไป ยกเว้นสองกรณีที่ประกาศจริงให้ชดเชยวันเดียว: สงกรานต์ และอาสาฬหบูชาคู่กับเข้าพรรษา
  - วันสำคัญทางพุทธศาสนาคิดจากชนิดปี (ปกติ/อธิกวาร/อธิกมาส) ของปฏิทินจันทรคติ ตรงกับวันที่ประกาศจริงปี 2563–2570 ทุกวัน ปีหลังจากนั้นเป็นวันตามปฏิทิน ซึ่งทางราชการยังไม่ได้ประกาศ
  - วันหยุดพิเศษที่ ครม. ประกาศเป็นปีๆ และวันพืชมงคล (กลางเดือนพฤษภาคมเสมอ) ไม่รู้ล่วงหน้า ผู้ใช้แก้วันสุดท้ายของรอบเองได้

## สรุป

- **ต่อยอดแอปเดิม ไม่ต้องเริ่มใหม่**: แอปมีบันทึกเร็ว อ่านสลิปในเครื่อง แดชบอร์ด 5 แบบ CSV และ CI ที่เซ็น APK ให้อยู่แล้ว
  ที่ยังขาดคือ "งบรายวัน" กับการปกป้องข้อมูลในเครื่อง
- **งบรายวัน**: ผู้ใช้บอกว่ามีเงินเท่าไร เงินเข้าครั้งหน้าเมื่อไร มีบิลอะไร และอยากเก็บเท่าไร แอปจะบอกทุกวันว่า
  **"วันนี้ใช้ได้อีก ฿…"** ถ้าไม่ใช้เกินงบของแต่ละวัน (และบิลไม่แพงกว่าที่ตั้งไว้) สิ้นรอบจะเหลือเงินเก็บครบเป้า
- **สูตรเขียนเป็น Kotlin และทดสอบแล้ว**: 13 test ผ่าน บน Kotlin 2.0.21 และ JUnit 4.13.2 (รุ่นเดียวกับใน repo)
  รวมการสุ่มทดสอบ 3,000 แผน (ภาคผนวก ก)
- **ความปลอดภัยอิง OWASP MASVS**: เข้ารหัสฐานข้อมูล (SQLCipher + Android Keystore), ล็อกแอปด้วย PIN/ลายนิ้วมือ,
  ปิดทางรั่วผ่าน backup และหน้า Recent apps, ไฟล์สำรองแบบเข้ารหัส, ปิดช่องโหว่ด้าน supply chain ใน CI
- **ควรทำก่อน**: ตั้งแต่ 30 ก.ย. 2569 ไทยเป็น 1 ใน 4 ประเทศแรกที่ Google เริ่มบังคับยืนยันตัวตนนักพัฒนา
  แอปที่แจก APK ทาง GitHub ควรลงทะเบียนชื่อแพ็กเกจและคีย์เซ็นไว้ (หัวข้อ 6)

## 1. สภาพปัจจุบัน (อ่านจากโค้ด)

| ด้าน | มีแล้ว | ยังขาด |
|---|---|---|
| บันทึกรายจ่าย | บันทึกเร็ว, อ่านสลิปด้วย OCR ในเครื่อง, เดาหมวดจากรายการก่อน ๆ | – |
| งบ | งบต่อเดือน + แถบ % บนการ์ดสรุป | งบรายวัน, รอบตามวันเงินเข้า, บิล, เงินเข้า, เป้าเก็บเงิน |
| ข้อมูล | SQLite `expenses.db` v1 (`categories`, `expenses`), จำนวนเงินเป็นสตางค์ (`Long`) | `onUpgrade` ยังว่าง ต้องมี migration ก่อนเพิ่มตาราง |
| ความปลอดภัย | ไม่มีสิทธิ์อินเทอร์เน็ต · รับรูปที่แชร์มาเฉพาะ `content://` · ถอดรูปด้วยตัวถอดของระบบแล้วส่งให้ OCR เป็นพิกเซล (OCR ไม่ได้อ่านไฟล์รูปเอง) · CSV กันสูตร จำกัด 10 MB และตรวจตัวเลขเข้มงวด · คีย์เซ็นอยู่ใน GitHub Secrets · เปิด R8 · JitPack ใช้ได้เฉพาะ Tesseract4Android · ไม่มี log | ดูรายการด้านล่าง |

ช่องโหว่ที่ต้องปิด เรียงจากสำคัญมากไปน้อย:

1. `android:allowBackup="true"`: ข้อมูลการเงินทั้งหมดถูกสำรองขึ้น Google Drive และย้ายไปเครื่องใหม่ได้ โดยแอปไม่ได้ควบคุม
2. ไม่มีล็อกแอป: ใครหยิบมือถือที่ปลดล็อกอยู่ก็เห็นรายจ่ายทุกรายการ
3. ฐานข้อมูลไม่ได้เข้ารหัสในระดับแอป (พึ่งการเข้ารหัสของระบบอย่างเดียว)
4. หน้า Recent apps แสดงภาพยอดเงินล่าสุด
5. ส่งออก CSV (ไม่เข้ารหัส) ได้ทันทีโดยไม่ต้องยืนยันตัวตน
6. CI: Actions ปักด้วย tag (`@v4`, `@v2`) ไม่ใช่ commit SHA, ไม่มี Gradle dependency verification หรือ Dependabot,
   และคีย์เซ็นจริงถูกถอดออกมาใช้ในทุก push ทุก branch
7. ยังไม่ได้ลงทะเบียนนักพัฒนากับ Google (หัวข้อ 6)

## 2. ฟีเจอร์งบรายวันเพื่อเก็บเงิน

### 2.1 ตั้งค่าครั้งแรก: 4 คำถาม

1. **เงินเข้าเมื่อไร**: ทุกวันที่ … ของเดือน / สิ้นเดือน / ทุกสัปดาห์ (ค่าขนม) / กำหนดเอง
   ได้เป็น "รอบงบ" เช่น 25 พ.ย. – 24 ธ.ค.
2. **ตอนนี้มีเงินใช้ได้เท่าไร** (ไม่รวมเงินเก็บ) ใส่ยอดที่เหลืออยู่ตอนนี้ แอปบวกรายจ่ายที่บันทึกไว้วันนี้กลับเข้าไปให้เอง
3. **บิลที่ต้องจ่ายในรอบนี้**: ค่าเช่า ค่าโทรศัพท์ ผ่อนของ ฯลฯ แอปจำไว้ใช้รอบถัดไป
4. **จะเก็บอะไรบ้างในรอบนี้**: ตั้งชื่อและยอดแบบเดียวกับบิล เช่น เงินเก็บ ฿3,000 กองทุน ฿1,500 แอปจำไว้ใช้รอบถัดไป (หัวข้อ 2.8)
   ใส่เงินสำรองฉุกเฉินเพิ่มได้ (ไม่บังคับ)

แอปเช็กว่าแผนทำได้จริงไหมจากประวัติที่มีอยู่แล้ว: ถ้างบต่อวันที่ได้ต่ำกว่าค่าใช้จ่ายเฉลี่ยต่อวันใน 30 วันล่าสุด
(ไม่นับหมวดค่าใช้จ่ายคงที่) มาก ให้บอกตรง ๆ เช่น "ปกติใช้วันละ ฿260 แผนนี้ให้วันละ ฿200 (−23%)"
พร้อมปุ่ม "ลดเป้า" หรือ "ยืดเวลา"

### 2.2 สูตร

ทุกจำนวนเป็นสตางค์

| สัญลักษณ์ | ความหมาย |
|---|---|
| M | เงินที่มีตอนเริ่มรอบ |
| I | เงินเข้าระหว่างรอบ (นับตั้งแต่วันที่เข้า) |
| B | บิลของรอบ: ยังไม่จ่ายกันยอดที่ตั้งไว้, จ่ายแล้วใช้ยอดจริงตั้งแต่วันที่จ่าย |
| G | เงินที่จะเก็บในรอบ: ยอดรวมของทุกรายการเงินเก็บ ส่วนที่เก็บเกินรายการนั้นหักตั้งแต่วันที่เก็บ (หัวข้อ 2.8) |
| E | เงินสำรอง (ไม่แตะ) |
| S | รายจ่ายทั่วไป (ไม่นับรายการที่เป็นการจ่ายบิล หรือที่ติ๊ก "ไม่นับในงบ") |

```
เงินสำหรับใช้ทั้งรอบ   P = M + I − B − G − E
งบวันนี้               L = ปัดลง( (P − S ก่อนวันนี้ − เงินที่กันเก็บเพิ่มแล้ว) ÷ จำนวนวันที่เหลือรวมวันนี้ )   ถ้าติดลบ L = 0
ใช้ได้อีกวันนี้         L − S ของวันนี้
```

สิ่งที่ได้จากสูตรนี้:

- **งบของวันนี้ไม่ลดตามที่ใช้วันนี้**: ผู้ใช้เห็นงบของวันคงที่ ส่วน "ใช้ได้อีก" ลดลงตามที่จ่าย
  (งบขยับเฉพาะเมื่อมีเงินเข้า หรือจ่ายบิลด้วยยอดที่ต่างจากที่ตั้งไว้)
- **ใช้เกินวันนี้** ส่วนเกินถูกเฉลี่ยไปลดงบของวันที่เหลือ **วันสุดท้าย** งบเท่ากับเงินที่เหลือทั้งหมด
- **คิดใหม่จากข้อมูลจริงทุกครั้ง** ไม่ต้องมีงานเบื้องหลังตอนเที่ยงคืน แก้หรือลบรายการย้อนหลัง หรือไม่ได้เปิดแอปหลายวัน ผลก็ยังถูก
- **รับประกัน**: ถ้าแผนตั้งได้ตั้งแต่ต้น (P ≥ 0) ไม่ใช้เกินงบของแต่ละวัน และบิลไม่แพงกว่าที่ตั้งไว้ สิ้นรอบจะเหลือเงินเก็บไม่น้อยกว่าเป้า
  (ทดสอบแบบสุ่ม 3,000 แผน)
- ปัดลงเป็นสตางค์ ไม่ใช้ `Double` กับเงิน เหมือนโค้ดเดิม

### 2.3 เงินที่เหลือของแต่ละวัน: 2 โหมด

| โหมด | เงินที่เหลือของวัน | ผล |
|---|---|---|
| ทบไป (ค่าเริ่มต้น) | เฉลี่ยเพิ่มให้วันที่เหลือ | วันต่อ ๆ ไปใช้ได้มากขึ้นเล็กน้อย |
| เก็บเพิ่ม | กันเป็นเงินเก็บทันทีเมื่อจบวัน | งบวันถัดไปเท่าเดิม แต่เงินเก็บโตเกินเป้า (ตัวช่วย "ทำเงินเพิ่ม") |

### 2.4 ตัวอย่าง (ตัวเลขตรงกับ unit test)

เงินเดือนออก 25 พ.ย. มีเงิน ฿15,000 · บิล ฿5,000 (ค่าเช่า 3,500 ค่าโทรศัพท์และเน็ต 600 ผ่อนมือถือ 900)
· อยากเก็บ ฿3,000 · สำรอง ฿1,000 · รอบ 25 พ.ย. – 24 ธ.ค. = 30 วัน

P = 15,000 − 5,000 − 3,000 − 1,000 = **฿6,000** จึงใช้ได้ **วันละ ฿200**

| วัน | งบ (ทบไป) | ใช้จริง | ผลของวัน | งบ (เก็บเพิ่ม) |
|---|---|---|---|---|
| 25 พ.ย. | 200.00 | 250.00 | เกิน 50.00 | 200.00 |
| 26 พ.ย. | 198.27 (5,750 ÷ 29) | 150.00 | เหลือ 48.27 | 198.27 |
| 27 พ.ย. | 200.00 (5,600 ÷ 28) | | | 198.27 (กันเก็บ 48.27 แล้ว: 5,551.73 ÷ 28) |

กรณีอื่นที่อยู่ใน test:

- ใช้วันละ 200 มาตลอด แล้ววันที่ 11 ของรอบได้เงินเพิ่ม ฿2,000 งบวันนั้นเป็น ฿300 (6,000 ÷ 20)
- ค่าโทรศัพท์จริง ฿1,120 (แพงกว่าที่ตั้งไว้ 520) จ่ายวันที่ 5 งบลดจาก ฿200 เหลือ ฿180
- ใช้ไป ฿6,500 ตั้งแต่วันแรก งบเป็น 0 และแสดงว่า "ขาด ฿500"

### 2.5 กรณีพิเศษ

- **เป้าเกินจริง** (P ≤ 0 ตั้งแต่ต้น): ไม่เริ่มรอบ เสนอเป้าที่ทำได้ หรือยืดเวลา
- **เงินหมดก่อนสิ้นรอบ**: งบเป็น 0 และบอกยอดที่ขาด ให้เลือกใช้เงินสำรอง ลดเป้ารอบนี้ หรือบันทึกเงินเข้า
- **จ่ายบิล**: ตอนบันทึกแตะ "นับในงบวันนี้" แล้วเลือก "จ่ายบิล: ค่าเช่า" รายการนี้จะไม่ลดงบรายวัน
  ถ้าอ่านสลิปแล้วยอดหรือชื่อผู้รับตรงกับบิลที่ยังไม่จ่าย ให้แอปเสนอให้เอง
- **บัตรเครดิต**: บันทึกตอนรูดเป็นรายจ่าย ตอนจ่ายบิลบัตรติ๊ก "ไม่นับในงบ" กันนับซ้ำ
- **บิลที่จ่ายหลายงวด**: แยกเป็นบิลหลายรายการ
- **การนับวัน**: อิงโซนเวลาของเครื่อง เหมือนแดชบอร์ดเดิม (`ZoneId.systemDefault()`)
- **จบรอบ**: สรุป "รอบนี้เก็บได้ ฿X (เป้า ฿3,000)" บันทึกเข้าเป้าหมาย แล้วเริ่มรอบใหม่ด้วยบิลชุดเดิม

### 2.6 หน้าจอที่เปลี่ยน

- **แดชบอร์ด**: การ์ดบนสุด "วันนี้ใช้ได้อีก ฿148" ใช้การ์ดไล่สีและตัวเลขวิ่ง (`AnimatedMoney`) ที่มีอยู่
  มีแถบ % ของงบ และบรรทัด "อีก 22 วันเงินเข้า · ยังเก็บได้ตามเป้า ฿3,000" ทั้งการ์ดเปลี่ยนเป็นสีเหลืองเมื่อใช้ถึง 80%
  และสีแดงเมื่อเกิน ("วันนี้ใช้เกินงบ −฿52 · พรุ่งนี้ใช้ได้ ฿198 แล้วยังเก็บได้ตามเป้า")
  ใต้การ์ดคือ 3 รายการล่าสุด แล้วจึงเป็นสรุปของวัน/สัปดาห์/เดือน/ปี อีโมจิอารมณ์มีเฉพาะตอนที่ไม่มีแผน
- **หน้าบันทึกรายจ่าย**: บอกใต้จำนวนเงินทันทีว่าหลังบันทึกวันนี้ใช้ได้อีกเท่าไร หรือเกิน เช่น "เกินงบวันนี้ ฿52 · พรุ่งนี้ใช้ได้ ฿198"
  และมีเมนู "นับในงบวันนี้" / "จ่ายบิล" / "ไม่นับในงบ"
- **หน้าใหม่ "แผนเก็บเงิน"**: ตั้งรอบ บิล และเงินเก็บ · เงินเก็บที่เก็บแล้วและยังไม่ได้เก็บ · รายการเงินเข้า · บิลที่จ่ายแล้วและยังไม่จ่าย
  · กราฟงบเทียบกับที่ใช้จริงรายวัน (ใช้กราฟแท่งเดิม) · ประวัติรอบที่ผ่านมา
- **ปุ่ม "+ เงินเข้า"**: เงินเดือน รายได้เสริม
- งบต่อเดือนแบบเดิมยังอยู่ สำหรับคนที่ไม่ใช้แผนเก็บเงิน ระหว่างที่มีแผน หน้าแรกแสดงงบของแผนอย่างเดียว

### 2.7 ตัวช่วยให้เงินเพิ่ม (เฟส 3)

- โหมด "เก็บเพิ่ม" (หัวข้อ 2.3)
- เก็บเงินแบบเดียวกับจ่ายบิล (หัวข้อ 2.8)
- **ออมก่อนใช้**: เงินเข้าระหว่างรอบ กัน X% เข้าเป้าทันที นับเข้า I เฉพาะส่วนที่เหลือ
- **เป้าหมายที่มียอดและกำหนดเวลา**: แถบความคืบหน้า และ "ถ้าเก็บแบบนี้จะถึงเป้าในอีก N เดือน"
  ถ้าตามหลังเป้า แอปคิดเป้าต่อรอบใหม่ เช่น เป้า ฿36,000 เก็บได้แล้ว ฿10,000 เหลือ 8 รอบ จะเป็นรอบละ ฿3,250
- **คำแนะนำจากข้อมูลจริง**: หมวดที่เพิ่มขึ้นมากที่สุดเทียบกับเดือนก่อน, "ลดหมวดเครื่องดื่ม 20% = เก็บเพิ่ม ฿X ต่อเดือน"
- **วันไม่ใช้เงิน** (no-spend streak)
- **แจ้งเตือน** (ผู้ใช้เลือกเปิด): สรุปท้ายวัน, บิลใกล้ครบกำหนด
- **Widget** หน้าจอหลัก "วันนี้ใช้ได้อีก" พร้อมโหมดซ่อนตัวเลข

### 2.8 เก็บเงินแบบเดียวกับจ่ายบิล (ทำแล้ว ธ.ค. 2569)

เงินเก็บเป็นรายการที่มีชื่อและยอดเหมือนบิล แอปกันเงินไว้ตั้งแต่วันแรกของรอบ ต่างกันที่การเก็บไม่ใช่รายจ่าย

- **ตั้งแผน**: มีรายการ "เงินเก็บ" ให้แล้วหนึ่งรายการ ใส่แค่ยอด (เว้นว่างได้) เพิ่มหรือเปลี่ยนชื่อได้ ไม่เกิน 30 รายการ
  รอบถัดไปได้รายการและยอดเดิม และกด "ใช้ยอดเดิม" เพื่อใส่เงินตั้งต้นของรอบก่อน
- **เก็บแล้ว**: แตะรายการในหน้าแผน ยอดที่เหลือใส่ไว้ให้ แก้ยอดและวันที่ได้ เก็บเป็นส่วนๆ ได้ ลบเพื่อเลิกทำได้
  หรือเลือก "เก็บเงิน" ตอนบันทึก และถ้าบันทึกช่วยจำในสลิปมีชื่อรายการเงินเก็บ แอปเลือกให้
- **ผลต่องบรายวัน** (คิดแยกทีละรายการ): เก็บไม่เกินที่ตั้งไว้ งบไม่เปลี่ยน · เก็บเกิน ส่วนที่เกินลดงบตั้งแต่วันที่เก็บ
  โหมด "เก็บเพิ่ม" ใช้เงินที่กันจากวันก่อนๆ ก่อน จึงลดงบเฉพาะส่วนที่ไม่พอ · ยังไม่ได้เก็บ แอปกันยอดที่ตั้งไว้ต่อไป
- **ยอดที่เก็บแล้วเป็นข้อเท็จจริง**: ลบแผนหรือเริ่มรอบใหม่แล้วยังอยู่ และรวมเป็น "เก็บแล้วรวมทุกรอบ" ยังไม่มีการถอนและยอดยกมา
- **รายการที่เคยบันทึกเป็นรายจ่าย "ไม่นับในงบ"**: เปิดแก้แล้วเลือก "เก็บเงิน" กลายเป็นเงินเก็บ โดยยอด วันเวลา และบันทึกช่วยจำอยู่ครบ
- **CSV** มีเฉพาะรายจ่ายเหมือนเดิม ส่วนไฟล์สำรองมีเงินเก็บด้วย

## 3. ข้อมูล

- เขียน `onUpgrade` ให้ย้ายทีละเวอร์ชันใน transaction พร้อม test ว่าข้อมูลเดิมอยู่ครบ
- Schema v2:

```sql
ALTER TABLE expenses ADD COLUMN bill_id INTEGER;                     -- เป็นการจ่ายบิลไหน (null = รายจ่ายทั่วไป)
ALTER TABLE expenses ADD COLUMN excluded INTEGER NOT NULL DEFAULT 0;  -- ไม่นับในงบ เช่น จ่ายบิลบัตรเครดิต
ALTER TABLE categories ADD COLUMN fixed INTEGER NOT NULL DEFAULT 0;   -- หมวดค่าใช้จ่ายคงที่
UPDATE categories SET fixed = 1 WHERE name IN ('บิล/ค่าน้ำไฟ', 'ที่พัก');

CREATE TABLE bills (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, amount INTEGER NOT NULL,
    due_day INTEGER, category_id INTEGER, active INTEGER NOT NULL DEFAULT 1);
CREATE TABLE plans (id INTEGER PRIMARY KEY AUTOINCREMENT, start_date TEXT NOT NULL, end_date TEXT NOT NULL,
    starting_money INTEGER NOT NULL, target INTEGER NOT NULL, reserve INTEGER NOT NULL DEFAULT 0,
    mode TEXT NOT NULL, goal_id INTEGER, saved INTEGER);            -- saved: บันทึกตอนปิดรอบ
CREATE TABLE plan_bills (plan_id INTEGER NOT NULL, bill_id INTEGER NOT NULL, planned INTEGER NOT NULL,
    PRIMARY KEY (plan_id, bill_id));                                  -- ยอดของรอบนั้น แก้แม่แบบแล้วรอบเก่าไม่เปลี่ยน
CREATE TABLE incomes (id INTEGER PRIMARY KEY AUTOINCREMENT, amount INTEGER NOT NULL, time INTEGER NOT NULL,
    note TEXT NOT NULL DEFAULT '');
CREATE TABLE goals (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, emoji TEXT NOT NULL,
    target INTEGER NOT NULL, deadline TEXT, done INTEGER NOT NULL DEFAULT 0);
CREATE TABLE goal_deposits (id INTEGER PRIMARY KEY AUTOINCREMENT, goal_id INTEGER NOT NULL,
    amount INTEGER NOT NULL, time INTEGER NOT NULL, source TEXT NOT NULL);  -- ปิดรอบ / เก็บเพิ่ม / ฝากเอง
CREATE INDEX idx_expenses_bill ON expenses(bill_id);
```

- ตาราง `goals` และ `goal_deposits` ในร่างนี้ไม่ได้สร้าง ใช้ schema v3 แทน (หัวข้อ 2.8):

```sql
CREATE TABLE pots (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, amount INTEGER NOT NULL,
    active INTEGER NOT NULL DEFAULT 1, sort INTEGER NOT NULL DEFAULT 0);  -- รายการเงินเก็บ และยอดที่ใช้กับรอบถัดไป
CREATE TABLE plan_pots (plan_id INTEGER NOT NULL, pot_id INTEGER NOT NULL, planned INTEGER NOT NULL,
    PRIMARY KEY (plan_id, pot_id));                                   -- ยอดของรอบนั้น plans.target คือผลรวม
CREATE TABLE deposits (id INTEGER PRIMARY KEY AUTOINCREMENT, pot_id INTEGER NOT NULL, amount INTEGER NOT NULL,
    time INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '');            -- เงินที่เก็บแล้ว
CREATE INDEX idx_deposits_time ON deposits(time);
```

  เป้าเก็บเงินของแผนเดิมกลายเป็นรายการชื่อ "เงินเก็บ" รายการเดียว ทั้งตอนอัปเดตแอปและตอนกู้ไฟล์สำรองที่ทำด้วย v2

- ค่าที่เกี่ยวกับเงิน รวมถึงงบต่อเดือนที่ตอนนี้อยู่ใน SharedPreferences ย้ายเข้าฐานข้อมูล เพื่อให้ถูกเข้ารหัสไปด้วยกัน
- ไฟล์ใหม่: `data/DailyBudget.kt` (สูตร เป็น Kotlin ล้วน รัน unit test ใน CI เดิมได้เลย), ส่วนอ่าน/เขียนแผนใน `Repository`,
  `ui/PlanScreen.kt`, การ์ดวันนี้ใน `DashboardScreen.kt`
- CSV ยังเป็นไฟล์รายจ่ายสำหรับเปิดใน Excel/Sheets (เพิ่มคอลัมน์ต่อท้ายได้ ไฟล์เก่ายังนำเข้าได้)
  ส่วนการสำรองข้อมูล "ทั้งหมด" ใช้ไฟล์สำรองแบบเข้ารหัส (หัวข้อ 4.3)

## 4. ความปลอดภัย

### 4.1 มาตรฐานที่ใช้

- **OWASP MASVS v2** 8 หมวด (STORAGE, CRYPTO, AUTH, NETWORK, PLATFORM, CODE, RESILIENCE, PRIVACY)
  ทดสอบตาม **OWASP MASTG** เป้าหมายคือผ่านโปรไฟล์ MAS-L1 ครบ และ MAS-L2 ในส่วนที่เกี่ยวกับข้อมูลการเงิน
  (การเก็บข้อมูล การเข้ารหัส การยืนยันตัวตน)
- **OWASP Mobile Top 10 (2024)** ใช้ทบทวนความเสี่ยงก่อนปล่อยแต่ละเวอร์ชัน
- **พ.ร.บ.คุ้มครองข้อมูลส่วนบุคคล พ.ศ. 2562 (PDPA)**: ข้อมูลอยู่ในเครื่องผู้ใช้เท่านั้น ผู้พัฒนาไม่ได้เก็บ ภาระจึงน้อย
  แต่ควรมีประกาศความเป็นส่วนตัวที่ชัดเจน ถ้าวันหน้ามีเซิร์ฟเวอร์ต้องทำตาม PDPA เต็มรูปแบบ
- **ข้อกำหนดของ Google**: ยืนยันตัวตนนักพัฒนา (หัวข้อ 6) และอัปเดต targetSdk ตามรอบ

### 4.2 ภัยที่ต้องรับมือ

| สถานการณ์ | มาตรการ |
|---|---|
| มือถือที่ปลดล็อกอยู่ถูกหยิบไปใช้หรือยืม | ล็อกแอปด้วย PIN + ลายนิ้วมือ, ล็อกอัตโนมัติ |
| คนข้าง ๆ เห็นหน้าจอ, หน้า Recent apps, แจ้งเตือนบนหน้าจอล็อก | ซ่อนภาพใน Recent apps, แจ้งเตือนไม่แสดงยอด, ห้ามจับภาพหน้าจอ (เลือกได้) |
| ข้อมูลออกไปทาง backup หรือการย้ายเครื่อง | ตัดออกจาก backup ทั้ง cloud และ device-transfer + ไฟล์สำรองเข้ารหัสที่ผู้ใช้ถือเอง |
| ไฟล์ฐานข้อมูลถูกดึงออก (เครื่อง root, มัลแวร์, ช่องโหว่อื่น) | SQLCipher + กุญแจที่ห่อด้วย Android Keystore |
| รูปหรือไฟล์อันตรายถูกแชร์เข้ามา | คงกฎเดิม: `content://` เท่านั้น, จำกัดพิกเซล, ถอดรูปด้วยระบบ, CSV จำกัดขนาด |
| ไลบรารีหรือ CI ถูกแทรกโค้ด | ปัก SHA, ตรวจ checksum ของ dependency, Dependabot, ใช้คีย์เซ็นเฉพาะงาน release |
| มีคนแจก APK ปลอมในชื่อแอปนี้ | ลงทะเบียนนักพัฒนา + ประกาศ SHA-256 ของใบรับรองให้ผู้ใช้ตรวจได้ |

### 4.3 งานตามหมวด MASVS

**STORAGE: การเก็บข้อมูล**

- ตั้ง `allowBackup="false"` และเพิ่ม `dataExtractionRules` ที่ exclude ทั้ง `cloud-backup` และ `device-transfer`
  เพราะบน Android 12 ขึ้นไป `allowBackup="false"` ห้ามแค่ cloud/ADB backup แต่ยังย้ายข้อมูลแบบเครื่องต่อเครื่องได้ (ภาคผนวก ค)
- เข้ารหัสฐานข้อมูลด้วย SQLCipher (`net.zetetic:sqlcipher-android`): คลาส `SQLiteOpenHelper` / `SQLiteDatabase` ของ SQLCipher
  ใช้แทนของ Android ได้เกือบตรงตัว โค้ด `Repository` เดิมแทบไม่ต้องแก้ (เปลี่ยน import, ส่งกุญแจ, เรียก `System.loadLibrary("sqlcipher")`)
- ย้ายฐานข้อมูลเดิมครั้งเดียว: เปิดไฟล์เดิม → `ATTACH` ไฟล์ใหม่พร้อมกุญแจ → `SELECT sqlcipher_export('encrypted')`
  → ตั้ง `PRAGMA user_version` ให้เท่าเดิม → ตรวจจำนวนแถว → ลบไฟล์เดิมรวม `-journal` / `-wal`
- ถ้าปลดกุญแจไม่ได้ (Keystore เสียหรือถูกล้าง) ห้ามสร้างฐานข้อมูลใหม่ทับเงียบ ๆ ให้บอกผู้ใช้และกู้จากไฟล์สำรอง
- ไม่ใช้ `EncryptedSharedPreferences` เพราะ Google เลิกพัฒนาไลบรารี `security-crypto` แล้ว ค่าที่อ่อนไหวให้อยู่ในฐานข้อมูลที่เข้ารหัส
- "ลบข้อมูลทั้งหมด" = ลบกุญแจใน Keystore + ลบไฟล์ (กุญแจหายแล้ว ข้อมูลกู้คืนไม่ได้)
- แจ้งเตือนบนหน้าจอล็อกใช้ `VISIBILITY_PRIVATE` คู่กับเวอร์ชันสาธารณะที่ไม่มียอดเงิน
- ✔ ตรวจ: ดึง `expenses.db` จาก debug build แล้ว `sqlite3` ต้องเปิดไม่ได้ · `adb shell bmgr backupnow com.nwx.expensetracker` ต้องไม่มีข้อมูลถูกสำรอง

**CRYPTO: การเข้ารหัส**

- กุญแจฐานข้อมูล: สุ่ม 32 ไบต์ด้วย `SecureRandom` แล้วห่อด้วยกุญแจ AES-256-GCM ใน Android Keystore (ลอง StrongBox ก่อน)
  เก็บไฟล์ที่ห่อแล้วใน `noBackupFilesDir` (ภาคผนวก ข)
- ไฟล์สำรองเข้ารหัส: รหัสผ่านของผู้ใช้ → PBKDF2-HMAC-SHA256 อย่างน้อย 600,000 รอบ (ค่าที่ OWASP แนะนำ) + salt สุ่ม 16 ไบต์
  → AES-256-GCM ไฟล์มี header บอกเวอร์ชันและพารามิเตอร์ บันทึกผ่านหน้าต่างเลือกไฟล์ของระบบ
  (ผู้ใช้เก็บลง Google Drive ได้ โดยแอปยังไม่ต้องมีสิทธิ์อินเทอร์เน็ต)
- ไม่ฝังกุญแจในโค้ด, ไม่ใช้ IV ซ้ำ, ไม่ใช้ ECB, ไม่คิดอัลกอริทึมเข้ารหัสเอง
- ✔ ตรวจ: ไฟล์สำรองเปิดด้วยรหัสผิดไม่ได้ และแก้ไฟล์แม้ 1 ไบต์ต้องถูกปฏิเสธ

**AUTH: การยืนยันตัวตน**

- ล็อกแอปด้วย PIN 6 หลัก + ลายนิ้วมือหรือใบหน้า (`BiometricPrompt` ระดับ `BIOMETRIC_STRONG`)
  `MainActivity` ต้องเปลี่ยนจาก `ComponentActivity` เป็น `FragmentActivity` เพราะ `BiometricPrompt` ต้องใช้
- ไม่เก็บตัว PIN: เก็บ salt + HMAC-SHA256 ของ PIN ที่คำนวณด้วยกุญแจ HMAC ใน Keystore
  (กุญแจออกจากเครื่องไม่ได้ จึงเอาไปเดา PIN นอกเครื่องไม่ได้) และเทียบแบบ constant-time
- ใส่ผิดซ้ำ: รอ 30 วินาที → 1 นาที → 5 นาที → 15 นาที ตัวนับเก็บถาวร (ปิดแอปแล้วไม่รีเซ็ต)
- ลืม PIN: ยืนยันด้วยรหัสล็อกหน้าจอของเครื่อง แล้วตั้ง PIN ใหม่
- ล็อกอัตโนมัติเมื่อแอปอยู่เบื้องหลังเกิน 1 นาที (ปรับได้) ด้วย `ProcessLifecycleOwner`
  **เริ่ม process ใหม่ต้องล็อกเสมอ** เพราะแอปนี้กู้หน้าจอเดิมกลับมาหลังระบบปิดแอป (`rememberSaveable`) จึงต้องไม่ข้ามหน้าล็อก
- สลิปที่แชร์เข้ามาขณะล็อก: พักไว้ แล้วเปิดหน้าบันทึกหลังปลดล็อก
- ยืนยันตัวตนซ้ำก่อน: ส่งออก CSV หรือไฟล์สำรอง, ปิดล็อก, เปลี่ยน PIN, ลบข้อมูลทั้งหมด
- ตัวเลือกเข้มงวด (MAS-L2): ผูกลายนิ้วมือเข้ากับกุญแจฐานข้อมูลด้วย `CryptoObject`
  แลกกับการที่ widget และแจ้งเตือนจะแสดงยอดเงินไม่ได้ขณะแอปล็อก
- ✔ ตรวจ: กด back, แชร์สลิปขณะล็อก, ให้ระบบปิด process แล้วเปิดกลับ, หมุนจอ, สลับธีม ต้องไม่ข้ามหน้าล็อกสักกรณี

**PLATFORM: การใช้แพลตฟอร์ม**

- ซ่อนภาพใน Recent apps: Android 13 ขึ้นไปใช้ `setRecentsScreenshotEnabled(false)` เครื่องเก่ากว่าใช้ `FLAG_SECURE` เมื่อเปิดล็อกแอป
- ตัวเลือก "ห้ามจับภาพหน้าจอ" (`FLAG_SECURE`) ให้ผู้ใช้เปิดเอง
- component ใหม่ (receiver ของแจ้งเตือน ฯลฯ) ตั้ง `exported="false"` ทั้งหมด ยกเว้น receiver ของ widget
  ตอนนี้มี `MainActivity` ตัวเดียวที่ export (launcher + แชร์สลิป)
- ✔ ตรวจ: Recent apps ไม่เห็นยอดเงิน · ดู component ที่ export ใน manifest ของ APK

**NETWORK: เครือข่าย**

- คงหลัก "ไม่มีสิทธิ์อินเทอร์เน็ต" และกันไม่ให้ไลบรารีใหม่แอบเพิ่ม: ใส่ `tools:node="remove"` ใน manifest และให้ CI ตรวจสิทธิ์ใน APK
- ถ้าวันหน้าจะซิงก์ข้ามเครื่อง ต้องทำ threat model ใหม่ (TLS, certificate pinning, เข้ารหัสในเครื่องก่อนส่ง, PDPA)

**CODE: คุณภาพโค้ด**

- ทุกช่องในฟอร์มใหม่ใช้ตัวตรวจเดิม (`Money.parse`, `safeTake`, จำกัดความยาว, ช่วงวันที่)
- SQL ใช้ `?` เสมอ รวมถึงใน migration (โค้ดเดิมทำถูกอยู่แล้ว)
- อัปเดต AGP / Kotlin / Compose BOM / targetSdk ตามรอบ และตรวจด้วย Android Lint ใน CI (ทำแล้ว ธ.ค. 2569: AGP 9.5.3, Kotlin 2.4.21,
  Compose BOM 2026.12.00, targetSdk 37 และ `lintDebug` ใน CI)

**RESILIENCE: กันการแก้ไขแอป** (ระดับพื้นฐานก็พอ เพราะข้อมูลเป็นของผู้ใช้และอยู่ในเครื่อง)

- R8 เปิดอยู่แล้ว
- หน้า "เกี่ยวกับแอป" แสดง SHA-256 ของใบรับรองที่เซ็นแอป ให้ผู้ใช้เทียบกับที่ประกาศใน README

**PRIVACY: ความเป็นส่วนตัว**

- ไม่ใส่ SDK โฆษณา, analytics หรือ crash report ของบุคคลที่สาม
- สิทธิ์ใหม่ที่ต้องขอมีแค่ "แจ้งเตือน" (Android 13 ขึ้นไป) ขอตอนผู้ใช้เปิดฟีเจอร์ ไม่ขอตอนเปิดแอป
- เพิ่มหน้า "ความเป็นส่วนตัว" ในแอปและไฟล์ `PRIVACY.md`: เก็บอะไรบ้าง (อยู่ในเครื่องเท่านั้น) ส่งออกและลบเองได้อย่างไร

### 4.4 CI และ supply chain

- ปัก GitHub Actions ด้วย commit SHA โดยเฉพาะ `softprops/action-gh-release` ซึ่งเป็นของบุคคลที่สามและได้สิทธิ์ `contents: write`
- เปิด Gradle dependency verification: รัน `gradle --write-verification-metadata sha256 testDebugUnitTest assembleRelease`
  แล้ว commit `gradle/verification-metadata.xml` (สำคัญกับ JitPack ที่ build ไลบรารีจาก source ตอนมีคนขอ)
- เพิ่ม `.github/dependabot.yml` สำหรับ `gradle` และ `github-actions`
- ขั้นตรวจ APK ใน CI: ต้องไม่มี `android.permission.INTERNET` (`aapt2 dump permissions`) และต้องไม่ debuggable
- ใช้คีย์เซ็นจริงเฉพาะตอน build เพื่อปล่อยเวอร์ชัน (default branch) โดยเก็บ secret ไว้ใน GitHub Environment ที่ต้องกดอนุมัติ
  ส่วน branch อื่นให้เซ็นด้วย debug key
- เปิด 2FA หรือ passkey ของบัญชี GitHub เพราะใครเข้าบัญชีได้ก็ปล่อยอัปเดตที่ติดตั้งทับเครื่องผู้ใช้ได้
- แสดง SHA-256 ของไฟล์ APK ในหน้า release

ทำแล้วในเฟส 0 ต่างจากด้านบนตรงนี้:

- verification metadata ปัก checksum เฉพาะ Tesseract4Android ที่มาจาก JitPack ส่วนไลบรารีจาก Google Maven
  และ Maven Central ตั้งเป็น trusted เพราะสองที่นี้แก้ไฟล์ของเวอร์ชันที่ปล่อยแล้วไม่ได้ ถ้าปักทุกไลบรารี
  checksum จะเปลี่ยนทุกครั้งที่อัปเดตไลบรารี ต้อง generate และตรวจไฟล์ใหม่ทุก PR ของ Dependabot
- เลิกใช้ `softprops/action-gh-release` ขั้นปล่อยเวอร์ชันใช้ `gh release create` ที่มากับ runner แทน
  จึงไม่มี action ของบุคคลที่สามได้สิทธิ์ `contents: write`
- ขั้น build ไม่มีคีย์เลย (APK เซ็นด้วย debug key) ขั้น release ใน environment `release` เซ็นใหม่ด้วย `apksigner`
  ของ Android SDK บน runner จึงไม่มี Gradle plugin หรือไลบรารีใดเห็นคีย์ และหน้า release แสดง SHA-256
  ของทั้งไฟล์ APK และใบรับรอง ถ้าใบรับรองไม่ตรงกับเวอร์ชันก่อนๆ จะไม่ปล่อย เพราะมือถือจะไม่ยอมให้ติดตั้งทับ
- Dependabot เสนออัปเดตเดือนละครั้ง รวมเป็น PR เดียวต่อประเภท และรอเวอร์ชันใหม่อย่างน้อย 7 วัน (`cooldown`)
- `gradle-wrapper.properties` มี `distributionSha256Sum`
- ตรวจ APK ด้วย `scripts/check-apk.py`: สิทธิ์ต้องอยู่ในรายการที่อนุญาต (ไม่มี INTERNET), ไม่ debuggable/testOnly,
  component ที่แอปอื่นเรียกได้มีแค่ `MainActivity` และ `ProfileInstallReceiver` (ต้องมีสิทธิ์ DUMP ซึ่งมีแค่ adb)
- Android Lint รันทุกครั้งที่ push (`lintDebug`) และไม่มีอะไรค้าง ส่วน Actions อัปเดตเป็นรุ่นที่ใช้ Node 24 แล้ว
- ก่อนปล่อย CI ใช้ APK ตัวที่จะปล่อยบน emulator เหมือนคนใช้ (`scripts/smoke-test.py`) เพราะ test อื่นทุกตัวรันกับ debug build
  ซึ่งไม่ผ่าน R8 (ย่อและเปลี่ยนชื่อโค้ด) และใช้ native library คนละชุดกับที่อยู่ใน APK

## 5. การทดสอบ

- **Unit test** (รันใน CI เดิมได้ทันที): `DailyBudgetTest` 13 กรณี (ภาคผนวก ก) ได้แก่ ตัวอย่างในหัวข้อ 2.4, ใช้เกิน, วันสุดท้าย,
  เงินหมด, เป้าเกินจริง, เงินเข้ากลางรอบ, บิลแพงกว่าที่ตั้ง, ปัดเศษในรอบ 31 วัน, สุ่ม 3,000 แผนว่าเก็บได้ครบเป้าเสมอ,
  โหมดเก็บเพิ่มให้งบนิ่ง, เป้าต่อรอบ และวันที่อยู่นอกรอบ
- **Migration test**: ย้าย v1 → v2 → v3 แล้วข้อมูลเดิมอยู่ครบ
- **Instrumented test บน emulator** (เพิ่ม job ใน CI): SQLCipher, Keystore และการย้ายฐานข้อมูลเดิม
  เพราะ SQLCipher ใช้ native library ของ Android จึงรันบน JVM ธรรมดาไม่ได้
- **ใช้ APK ตัวจริงบน emulator** (`scripts/smoke-test.py` ใน CI, Android 12, 15 และ 17): บันทึกรายจ่ายแล้วปิดเปิดใหม่, ทางลัดบนไอคอน,
  ฟอร์มที่พิมพ์ค้างยังอยู่เมื่อ Android ปิดแอป, แชร์สลิปเข้ามา, แอปถามเรื่องล็อกหลังรายการที่ 3,
  ตั้ง PIN แล้วเปิดด้วย PIN อื่นไม่ได้,
  อัปเดตจากเวอร์ชัน 1.0.16 ที่ยังไม่เข้ารหัสแล้วข้อมูลเดิมอยู่ครบ
- **เช็กลิสต์ก่อนปล่อยทุกเวอร์ชัน** (อิง MASTG) ข้อที่ขึ้นต้นด้วย 🤖 นั้น CI ตรวจให้ทุกครั้ง:
  - [ ] 🤖 `expenses.db` เข้ารหัส และไม่มีไฟล์ใดของแอปในเครื่องที่อ่านข้อความที่พิมพ์หรือ PIN ได้
  - [ ] `bmgr backupnow` และการย้ายเครื่องไม่มีข้อมูลติดไป
  - [ ] Recent apps ไม่เห็นยอดเงิน และแจ้งเตือนบนหน้าจอล็อกไม่มียอดเงิน
  - [ ] 🤖 `adb logcat` ระหว่างใช้งานไม่มีบันทึกช่วยจำที่พิมพ์หรือ PIN
  - [ ] 🤖 APK ไม่มีสิทธิ์ INTERNET, ไม่ debuggable, export เฉพาะ component ที่ตั้งใจ
  - [ ] หน้าล็อกไม่ถูกข้ามในทุกกรณีของหัวข้อ AUTH
  - [ ] ใส่ PIN ผิดซ้ำแล้วต้องรอตามที่ออกแบบ แม้ปิดเปิดแอปใหม่
  - [ ] ไฟล์สำรอง: รหัสผิดเปิดไม่ได้ และไฟล์ที่ถูกแก้ถูกปฏิเสธ
  - [ ] (ไม่บังคับ) สแกน APK ด้วย MobSF
- **ทดลองใช้จริง 1 รอบเงินเดือน** ก่อนปล่อยเวอร์ชัน 2.0

## 6. การแจกแอป: การยืนยันตัวตนนักพัฒนาของ Google

- **สถานะ**: เริ่ม 30 ก.ย. 2569 ในบราซิล อินโดนีเซีย สิงคโปร์ และไทย บนเครื่องที่ผ่านการรับรองของ Google ที่ใช้ Android 8 ขึ้นไป
  และจะขยายทั่วโลกในปี 2570
- **ขอบเขตในเอกสารของ Google ยังไม่ชัด**: หน้าหลักบอกว่าช่วงแรกคุ้มครองการติดตั้งจาก "สโตร์ที่เข้าร่วม"
  (Google Play, Galaxy Store, Xiaomi GetApps, OPPO, vivo, HONOR, Transsion) แต่หน้าคู่มือบอกว่าข้อกำหนดใช้กับแอปบนเครื่องที่ผ่านการรับรอง
  "ไม่ว่าดาวน์โหลดจากที่ใด" และแอปที่ไม่ได้ลงทะเบียนต้องติดตั้งผ่าน ADB หรือ "advanced flow" ที่มีขั้นตอนเพิ่ม
  สรุปคือผู้ใช้ที่โหลด APK จาก GitHub อาจติดตั้งยากขึ้น จึงควรลงทะเบียนไว้
- **ขั้นตอน** (Android Developer Console):
  1. สมัครบัญชี (บัญชี Google ต้องเปิด 2-Step Verification)
  2. ยืนยันตัวตน
  3. ลงทะเบียนชื่อแพ็กเกจ `com.nwx.expensetracker` พร้อม SHA-256 ของใบรับรองคีย์เซ็น
  4. พิสูจน์ความเป็นเจ้าของด้วยการอัปโหลด APK ที่เซ็นด้วยคีย์นั้น
- ดู SHA-256 ของคีย์: `keytool -list -v -keystore release.p12 -storetype PKCS12 -alias expense-tracker`
- **เลือกประเภทบัญชี**: แจกให้คนรู้จักไม่เกิน 50 เครื่อง ใช้บัญชี limited distribution ได้ฟรี ไม่ต้องใช้บัตรประชาชน
  (ออกแบบมาสำหรับนักเรียน ครู และงานอดิเรก) ถ้าแจกสาธารณะผ่านลิงก์ใน README ต้องใช้บัญชีแบบเต็ม
  (ตรวจเอกสารและค่าธรรมเนียมในหน้า FAQ ของ Google) และมีแนวทางเฉพาะสำหรับแอปโอเพนซอร์สด้วย

## 7. ลำดับงาน

| เฟส | งาน | ประมาณ* |
|---|---|---|
| 0 เตรียม | migration framework + test · ปัก SHA, verification metadata, Dependabot, ตรวจสิทธิ์ APK ใน CI · ลงทะเบียนนักพัฒนา | 2–3 วัน |
| 1 งบรายวัน | `DailyBudget.kt` + test · schema v2 · หน้าตั้งแผน · การ์ด "วันนี้ใช้ได้อีก" · บิล · เงินเข้า · เตือนตอนบันทึก | 1–2 สัปดาห์ |
| 2 ปกป้องข้อมูล | SQLCipher + Keystore + ย้ายฐานข้อมูลเดิม · ปิด backup · ไฟล์สำรองเข้ารหัส · ล็อกแอป · ซ่อน Recent apps · ยืนยันก่อนส่งออก | 1–2 สัปดาห์ |
| 3 ทำเงินเพิ่ม | โหมดเก็บเพิ่ม · เป้าหมาย · ออมก่อนใช้ · สรุปจบรอบ · แจ้งเตือน · widget | 1–2 สัปดาห์ |
| 4 ปล่อย 2.0 | เช็กลิสต์ความปลอดภัย · ทดลองใช้จริง 1 รอบ · อัปเดต README และ PRIVACY | 1 สัปดาห์ + 1 รอบเงินเดือน |

\* ประมาณสำหรับคนเดียวทำเต็มเวลา

ข้อควรระวัง: workflow ตอนนี้ปล่อย APK ให้ผู้ใช้ทันทีที่ push เข้า default branch จึงควรทำเฟส 1 และ 2 บน branch แยก
แล้วรวมเข้า default branch พร้อมกัน ข้อมูลรายรับและเงินเก็บจะไม่เคยอยู่ในฐานข้อมูลที่ไม่เข้ารหัส และย้ายฐานข้อมูลแค่รอบเดียว

## 8. เรื่องที่ต้องตัดสินใจ

1. รอบงบค่าเริ่มต้น: รายเดือนตามเงินเดือน หรือรายสัปดาห์แบบค่าขนมนักเรียน (ตอนนี้: รายเดือน)
2. เงินที่เหลือรายวัน ค่าเริ่มต้นเป็น "ทบไป" หรือ "เก็บเพิ่ม" (ตอนนี้: ทบไป)
3. ล็อกแอปเปิดเป็นค่าเริ่มต้นไหม (ตอนนี้: ถามผู้ใช้ครั้งเดียวหลังบันทึกครบ 3 รายการ)
4. ต้องการโหมดเข้มงวด (ผูกลายนิ้วมือกับกุญแจฐานข้อมูล) ไหม (ตอนนี้: ยังไม่ทำ)
5. แจกแบบจำกัดไม่เกิน 50 เครื่อง หรือแจกสาธารณะ

## ภาคผนวก ก: สูตรคำนวณ (Kotlin ทดสอบแล้ว)

`app/src/main/java/com/nwx/expensetracker/data/DailyBudget.kt` ไม่พึ่ง Android จึงทดสอบด้วย JUnit ใน CI เดิมได้

```kotlin
package com.nwx.expensetracker.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What happens to the part of a day's limit that isn't spent. */
enum class LeftoverMode {
    /** Spread over the days left, so the following days' limits grow a little. */
    ROLLOVER,
    /** Set aside as extra savings when the day ends, so later limits stay the same. */
    SAVE,
}

/** A bill due in the period. Its [planned] amount is held back until it is paid; after that, what was paid counts. */
data class PlannedBill(
    val name: String,
    val planned: Long,
    val paidOn: LocalDate? = null,
    val paid: Long = 0,
)

/** One budget period, e.g. payday to the day before the next payday. Amounts are in satang. */
data class SavingsPlan(
    val start: LocalDate,
    val end: LocalDate,
    /** Money available for the period on [start], savings not included. */
    val startingMoney: Long,
    /** To still have at the end of the period. */
    val savingsTarget: Long,
    /** Emergency money that stays untouched. */
    val reserve: Long = 0,
    val bills: List<PlannedBill> = emptyList(),
    val mode: LeftoverMode = LeftoverMode.ROLLOVER,
) {
    init {
        require(!end.isBefore(start)) { "period ends before it starts" }
        require(startingMoney >= 0 && savingsTarget >= 0 && reserve >= 0) { "negative amount" }
        require(bills.all { it.planned >= 0 && it.paid >= 0 }) { "negative bill" }
    }

    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
}

data class DayBudget(
    /** May be spent today; 0 once the money for spending has run out. */
    val limit: Long,
    /** Spent today, bills not included. */
    val spent: Long,
    /** Days left in the period, today included. */
    val daysLeft: Int,
    /** Money for spending left for the rest of the period after today's spending; negative = overspent. */
    val left: Long,
    /** Leftovers set aside so far in [LeftoverMode.SAVE]. */
    val savedExtra: Long,
) {
    /** Left to spend today; negative = over today's limit. */
    val remaining: Long get() = limit - spent
}

object DailyBudget {
    /**
     * Today's limit: the money for spending that is still left, shared evenly over the days left.
     * It is worked out again from the records every time, so edits to earlier days and days the
     * app wasn't opened need no special handling.
     *
     * [spentByDay]: spending per day, bill payments excluded. [incomeByDay]: money received during the period.
     */
    fun today(
        plan: SavingsPlan,
        today: LocalDate,
        spentByDay: Map<LocalDate, Long>,
        incomeByDay: Map<LocalDate, Long> = emptyMap(),
    ): DayBudget {
        require(today in plan) { "$today is outside the period" }
        var income = 0L
        var spentBefore = 0L
        var savedExtra = 0L
        var day = plan.start
        while (true) {
            income += incomeByDay[day] ?: 0L
            val bills = plan.bills.sumOf { b -> if (b.paidOn != null && !b.paidOn.isAfter(day)) b.paid else b.planned }
            val forSpending = plan.startingMoney + income - bills - plan.savingsTarget - plan.reserve
            val available = forSpending - spentBefore - savedExtra
            val daysLeft = ChronoUnit.DAYS.between(day, plan.end).toInt() + 1
            val limit = if (available > 0) available / daysLeft else 0L
            val spent = spentByDay[day] ?: 0L
            if (day == today) return DayBudget(limit, spent, daysLeft, available - spent, savedExtra)
            if (plan.mode == LeftoverMode.SAVE) savedExtra += (limit - spent).coerceAtLeast(0L)
            spentBefore += spent
            day = day.plusDays(1)
        }
    }

    /** Saved in a finished period: what is left after bills and spending, not counting the untouched reserve. */
    fun saved(plan: SavingsPlan, spentByDay: Map<LocalDate, Long>, incomeByDay: Map<LocalDate, Long> = emptyMap()): Long {
        val income = incomeByDay.filterKeys { it in plan }.values.sum()
        val spent = spentByDay.filterKeys { it in plan }.values.sum()
        val bills = plan.bills.sumOf { if (it.paidOn != null) it.paid else it.planned }
        return plan.startingMoney + income - bills - spent - plan.reserve
    }

    /** Savings needed per period to reach [goal] from [saved] in [periodsLeft] periods, rounded up. */
    fun targetPerPeriod(goal: Long, saved: Long, periodsLeft: Int): Long {
        require(periodsLeft > 0) { "no periods left" }
        val missing = (goal - saved).coerceAtLeast(0L)
        return (missing + periodsLeft - 1) / periodsLeft
    }
}
```

<details>
<summary>DailyBudgetTest.kt (13 test ผ่านทั้งหมด)</summary>

```kotlin
package com.nwx.expensetracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs
import kotlin.random.Random

class DailyBudgetTest {
    private fun baht(b: Long) = b * 100
    private val start = LocalDate.of(2026, 11, 25) // payday
    private val end = LocalDate.of(2026, 12, 24) // day before the next payday: 30 days
    private fun day(n: Int): LocalDate = start.plusDays(n - 1L)

    private val bills = listOf(
        PlannedBill("ค่าเช่า", baht(3_500)),
        PlannedBill("ค่าโทรศัพท์และเน็ต", baht(600)),
        PlannedBill("ผ่อนมือถือ", baht(900)),
    )

    private fun plan(mode: LeftoverMode = LeftoverMode.ROLLOVER, bills: List<PlannedBill> = this.bills) = SavingsPlan(
        start, end, startingMoney = baht(15_000), savingsTarget = baht(3_000), reserve = baht(1_000), bills = bills, mode = mode,
    )

    @Test
    fun firstDaySharesWhatIsLeftOverThirtyDays() {
        val d = DailyBudget.today(plan(), day(1), emptyMap())
        assertEquals(30, d.daysLeft)
        assertEquals(baht(200), d.limit) // (15,000 - 5,000 - 3,000 - 1,000) / 30
        assertEquals(baht(6_000), d.left)
    }

    @Test
    fun overspendingLowersTheFollowingDays() {
        val spent = mapOf(day(1) to baht(250), day(2) to baht(150))
        val d2 = DailyBudget.today(plan(), day(2), spent)
        assertEquals(19_827L, d2.limit) // 5,750 / 29 = 198.27
        assertEquals(4_827L, d2.remaining)
        assertEquals(baht(200), DailyBudget.today(plan(), day(3), spent).limit) // 5,600 / 28
    }

    @Test
    fun saveModeSetsLeftoversAside() {
        val spent = mapOf(day(1) to baht(250), day(2) to baht(150))
        val d3 = DailyBudget.today(plan(LeftoverMode.SAVE), day(3), spent)
        assertEquals(4_827L, d3.savedExtra) // 48.27 from day 2
        assertEquals(19_827L, d3.limit) // 5,551.73 / 28 = 198.27, unchanged
    }

    @Test
    fun lastDayMayUseEverythingLeft() {
        val spent = (1..29).associate { day(it) to baht(190) }
        val d = DailyBudget.today(plan(), day(30), spent)
        assertEquals(1, d.daysLeft)
        assertEquals(baht(6_000 - 29 * 190), d.limit)
    }

    @Test
    fun overspentPeriodGivesZeroAndShowsTheShortfall() {
        val d = DailyBudget.today(plan(), day(2), mapOf(day(1) to baht(6_500)))
        assertEquals(0L, d.limit)
        assertEquals(-baht(500), d.left)
    }

    @Test
    fun targetTooHighGivesZero() {
        assertEquals(0L, DailyBudget.today(plan().copy(savingsTarget = baht(10_000)), day(1), emptyMap()).limit)
    }

    @Test
    fun incomeCountsFromTheDayItArrives() {
        val spent = (1..10).associate { day(it) to baht(200) }
        val income = mapOf(day(11) to baht(2_000))
        assertEquals(baht(200), DailyBudget.today(plan(), day(10), spent, income).limit)
        assertEquals(baht(300), DailyBudget.today(plan(), day(11), spent, income).limit) // (4,000 + 2,000) / 20
    }

    @Test
    fun billCostingMoreThanPlannedLowersTheLimitFromTheDayItIsPaid() {
        val spent = (1..4).associate { day(it) to baht(200) }
        val paidMore = bills.map { if (it.name == "ค่าโทรศัพท์และเน็ต") it.copy(paidOn = day(5), paid = baht(1_120)) else it }
        assertEquals(baht(200), DailyBudget.today(plan(bills = paidMore), day(4), spent).limit) // 5,400 / 27
        assertEquals(baht(180), DailyBudget.today(plan(bills = paidMore), day(5), spent).limit) // (5,200 - 520) / 26
    }

    @Test
    fun spendingExactlyTheLimitEndsWithExactlyTheTarget() {
        for (mode in LeftoverMode.entries) {
            val p = plan(mode).copy(end = start.plusDays(30)) // 31 days: 6,000 doesn't divide evenly
            val spent = mutableMapOf<LocalDate, Long>()
            var d = p.start
            while (!d.isAfter(p.end)) {
                spent[d] = DailyBudget.today(p, d, spent).limit
                d = d.plusDays(1)
            }
            assertEquals(baht(3_000), DailyBudget.saved(p, spent))
        }
    }

    @Test
    fun stayingWithinEachDaysLimitAlwaysReachesTheTarget() {
        val rnd = Random(2569)
        repeat(3_000) {
            val len = rnd.nextInt(1, 63)
            val s = LocalDate.of(2026, 1, 1).plusDays(rnd.nextLong(0, 730))
            val p = SavingsPlan(
                start = s,
                end = s.plusDays(len - 1L),
                startingMoney = rnd.nextLong(0, 5_000_000),
                savingsTarget = rnd.nextLong(0, 1_000_000),
                reserve = rnd.nextLong(0, 300_000),
                bills = List(rnd.nextInt(0, 4)) { PlannedBill("b$it", rnd.nextLong(0, 500_000)) },
                mode = if (rnd.nextBoolean()) LeftoverMode.SAVE else LeftoverMode.ROLLOVER,
            )
            val income = mutableMapOf<LocalDate, Long>()
            val spent = mutableMapOf<LocalDate, Long>()
            var bills = p.bills
            for (i in 0 until len) {
                val d = s.plusDays(i.toLong())
                if (rnd.nextInt(10) == 0) income[d] = rnd.nextLong(1, 300_000)
                // Bills are paid on random days, never for more than planned.
                bills = bills.map { b ->
                    if (b.paidOn == null && rnd.nextInt(8) == 0) b.copy(paidOn = d, paid = rnd.nextLong(0, b.planned + 1)) else b
                }
                val today = DailyBudget.today(p.copy(bills = bills), d, spent, income)
                assertTrue(today.limit >= 0)
                spent[d] = rnd.nextLong(0, today.limit + 1)
            }
            val saved = DailyBudget.saved(p.copy(bills = bills), spent, income)
            val forSpending = p.startingMoney - p.bills.sumOf { it.planned } - p.savingsTarget - p.reserve
            if (forSpending >= 0) assertTrue("saved $saved < target ${p.savingsTarget} for $p", saved >= p.savingsTarget)
        }
    }

    @Test
    fun saveModeKeepsTheLimitSteady() {
        val rnd = Random(7)
        val p = plan(LeftoverMode.SAVE).copy(end = start.plusDays(30))
        val spent = mutableMapOf<LocalDate, Long>()
        var previous: Long? = null
        var d = p.start
        while (!d.isAfter(p.end)) {
            val b = DailyBudget.today(p, d, spent)
            previous?.let { assertTrue("limit moved from $it to ${b.limit}", abs(b.limit - it) <= 1) }
            previous = b.limit
            spent[d] = rnd.nextLong(0, b.limit + 1)
            d = d.plusDays(1)
        }
    }

    @Test
    fun goalTargetPerPeriod() {
        assertEquals(baht(3_000), DailyBudget.targetPerPeriod(baht(36_000), 0, 12))
        assertEquals(baht(3_250), DailyBudget.targetPerPeriod(baht(36_000), baht(10_000), 8))
        assertEquals(1L, DailyBudget.targetPerPeriod(10L, 0, 12)) // rounded up so the goal is reached
        assertEquals(0L, DailyBudget.targetPerPeriod(baht(100), baht(150), 3))
    }

    @Test(expected = IllegalArgumentException::class)
    fun dayOutsideThePeriodIsRejected() {
        DailyBudget.today(plan(), end.plusDays(1), emptyMap())
    }
}
```

</details>

## ภาคผนวก ข: กุญแจฐานข้อมูลด้วย Android Keystore (โครง)

```kotlin
package com.nwx.expensetracker.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The database key: 32 random bytes, kept only wrapped (AES-GCM) by a key that never leaves the
 * Android Keystore. The wrapped copy lives in noBackupFilesDir, so it is never backed up or transferred.
 */
object DbKey {
    private const val ALIAS = "db-key-wrap"
    private const val FILE = "db.key"

    fun get(context: Context): ByteArray {
        val file = AtomicFile(File(context.noBackupFilesDir, FILE))
        val wrapKey = wrappingKey()
        if (file.baseFile.exists()) {
            // Fails (AEADBadTagException) if the Keystore key was lost: never replace the database
            // silently then; tell the user and offer to restore a backup.
            val blob = file.readFully()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(128, blob, 0, 12))
            return cipher.doFinal(blob, 12, blob.size - 12)
        }
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey) // the Keystore picks a fresh random IV
        val sealed = cipher.iv + cipher.doFinal(key)
        val out = file.startWrite()
        try {
            out.write(sealed)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        return key
    }

    /** "Delete all data": without this key the database can never be opened again. */
    fun destroy(context: Context) {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS)
        AtomicFile(File(context.noBackupFilesDir, FILE)).delete()
    }

    private fun wrappingKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        fun generate(strongBox: Boolean): SecretKey {
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .apply { if (strongBox) setIsStrongBoxBacked(true) }
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                .apply { init(spec) }
                .generateKey()
        }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return generate(strongBox = true)
            } catch (e: StrongBoxUnavailableException) {
                // No secure element on this phone: the TEE-backed Keystore is used instead.
            }
        }
        return generate(strongBox = false)
    }
}
```

โค้ดส่วนนี้คอมไพล์ผ่าน (Kotlin 2.0.21, ไม่มี warning) กับ stub ที่จำลองลายเซ็น API ของ Android แต่ยังไม่ได้รันบนเครื่องจริง ต้องทดสอบด้วย instrumented test (หัวข้อ 5)

## ภาคผนวก ค: manifest และกฎ backup

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <!-- The app works offline: strip network access even if a library asks for it (CI checks the APK too). -->
    <uses-permission android:name="android.permission.INTERNET" tools:node="remove" />

    <application
        android:allowBackup="false"
        android:dataExtractionRules="@xml/data_extraction_rules"
        ... >
```

`res/xml/data_extraction_rules.xml`

```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- Android 12+: allowBackup="false" stops cloud backups but not device-to-device transfers. -->
<data-extraction-rules>
    <cloud-backup>
        <exclude domain="database" path="." />
        <exclude domain="sharedpref" path="." />
        <exclude domain="file" path="." />
    </cloud-backup>
    <device-transfer>
        <exclude domain="database" path="." />
        <exclude domain="sharedpref" path="." />
        <exclude domain="file" path="." />
    </device-transfer>
</data-extraction-rules>
```

ตรวจผลจริงด้วย `adb shell bmgr backupnow com.nwx.expensetracker` และขั้นตอนทดสอบ backup/restore ในเอกสาร Android

`MainActivity`

```kotlin
class MainActivity : FragmentActivity() { // BiometricPrompt needs a FragmentActivity
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        if (Repository.get(this).blockScreenshots) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // ...
    }
}
```

## แหล่งอ้างอิง

- OWASP MASVS: https://mas.owasp.org/MASVS/
- OWASP MASTG: https://mas.owasp.org/MASTG/
- OWASP Mobile Top 10: https://owasp.org/www-project-mobile-top-10/
- OWASP Password Storage Cheat Sheet (PBKDF2): https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html
- Android developer verification: https://developer.android.com/developer-verification
  และคู่มือ https://developer.android.com/developer-verification/guides
- Android Auto Backup และ data extraction rules: https://developer.android.com/identity/data/autobackup
- ความเสี่ยงด้าน backup (MASVS-STORAGE): https://developer.android.com/privacy-and-security/risks/backup-best-practices
- การเลิกพัฒนา `security-crypto`: https://developer.android.com/jetpack/androidx/releases/security
- SQLCipher for Android: https://github.com/sqlcipher/sqlcipher-android
- สำนักงานคณะกรรมการคุ้มครองข้อมูลส่วนบุคคล (PDPA): https://www.pdpc.or.th/
