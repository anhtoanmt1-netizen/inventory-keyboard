# Keyboard Scan - SPX 2.0: danh sách thay đổi

Quét mã không đổi: `BarcodeAnalyzer`, `ScanOverlayView`, `onCode()` (chống trùng, độ trễ sau quét, gửi Enter), cấu hình camera 1280x720
và toàn bộ giá trị độ nhạy đều giữ nguyên từng dòng. Các file `BarcodeAnalyzer.kt`, `ScanOverlayView.kt`, `KeySound.kt`,
`TelexEngine.kt`, `ClipStore.kt`, `App.kt` không bị sửa.

## Yêu cầu nâng cấp
1. **Thao tác bàn phím**: vuốt ngang phím Space để dời con trỏ (độ nhạy, rung chỉnh được); phím Xóa rung nhẹ từng ký tự, giữ thì xóa nhanh dần (~120 ms xuống ~28 ms trong 2,2 giây). Áp dụng cho cả phím Xóa ở bảng Scan.
2. **Clipboard**: nút con mắt trên mỗi thẻ mở bảng nổi giữa màn hình (`ClipViewer`): văn bản cuộn được, ảnh zoom (hai ngón, chạm đúp, nút − / + / Vừa khung); nút Dán, Sao chép, Ghim, Xóa (chạm hai lần).
3. **Thanh điều chỉnh**: mọi thanh trượt (Giao diện, Tùy chỉnh nút Scan, Cài đặt, bảng chọn màu) có nút − / + (giữ để lặp) và rung nhẹ mỗi khi giá trị đổi.
4. **Phím Space riêng**: tab "Space" trong Tùy chỉnh giao diện (nền, viền, 3D, bóng, ảnh tải lên, chữ, độ rộng, vuốt con trỏ), lưu theo từng giao diện.
5. **Xuất / Nhập**: màn hình riêng cho Giao diện và Cài đặt, bằng File `.spx` (kèm ảnh) hoặc mã QR (tự chia nhiều mã, quét bằng camera hoặc từ ảnh).
6. **Tùy chỉnh nút Scan**: hàng trên và hàng dưới, tối đa 10 nút mỗi hàng, chuyển nút giữa hàng trên / hàng dưới / nhóm Công cụ, thêm nút vào Công cụ.
7. **Bố cục**: hàng trên = Công cụ, Quét, Bàn phím, Clipboard, Cài đặt, Đổi bàn phím (dùng chung, đã bỏ khỏi dưới bàn phím), Ẩn. Hàng dưới = Camera, Flash, Luôn sáng, Giảm sáng, Xóa, Enter. Công cụ = Tự Enter, Bật / tắt âm thanh phím, Chọn nhanh âm thanh.
8. **Tùy chọn nhà phát triển**: nhấn liên tiếp 5 lần vào logo SPX ở cài đặt để mở / ẩn; chỉnh nội dung, định dạng, 13 hiệu ứng chữ, viền phát sáng, cầu vồng, vệt sáng...

## Dọn dẹp
- Rung có hai đường riêng nay dùng chung `Haptics` (hành vi rung khi quét thành công giữ nguyên).
- Phiên bản 2.0 (versionCode 2). Thêm thư viện `com.google.zxing:core:3.5.3` (chỉ để tạo mã QR).
- Cài đặt bố cục nút cũ vẫn đọc được: kích thước, căn lề và ảnh nút riêng được giữ; nút mới nằm đúng vị trí mặc định.

## Đợt bổ sung (bản 2.1)
1. **Nhóm Công cụ nổi phía trên bàn phím**: mở thành bảng nổi (cửa sổ riêng) ngay trên bàn phím, canh giữa theo nút Công cụ; không nằm trong layout nên không làm bàn phím cao thêm; một hàng gọn, tự thu lại sau khi dùng. Nếu máy không cho cửa sổ nổi thì tự chuyển sang hiện ngay dưới hàng trên (phương án dự phòng).
2. **Bo góc nút Scan**: thanh "Bo góc nút" (0 - 30 dp, hoặc "theo giao diện") trong Tùy chỉnh nút Scan, áp dụng đồng bộ cho hàng trên, hàng dưới và nhóm Công cụ; xem trước dùng đúng giao diện thật.
3. **Hướng dẫn nhanh có hình minh họa**: 6 nhóm, 17 mục, mỗi mục một khung hình cố định cùng kích thước; hình dựng từ chính nút / bàn phím / phím Space thật theo giao diện hiện tại, tự dựng lại khi quay về từ màn tùy chỉnh. Mở / thu gọn bằng một nút nên màn cài đặt vẫn nhẹ.
4. **Chỉnh sửa nút**: thêm mục "CHỈNH SỬA NÚT" chọn trực tiếp từng nút ở cả ba khu vực (ô nút đúng hình thật), mỗi nút có hình ảnh riêng (THÊM / ĐỔI HÌNH ẢNH, kích thước, vị trí, thu phóng).
5. **Danh sách chọn nút**: thiết kế lại cho danh sách "thêm vào Công cụ", danh sách nút đang có trong Công cụ (và hai hàng còn lại), hộp thoại chuyển khu vực: mỗi nút có hình thật, tên, mô tả, vị trí hiện tại, cùng phong cách thẻ của ứng dụng.

## Sửa lỗi build
- Guide.kt: hàm `lp` nhận thêm tham số trọng số (sửa lỗi "Too many arguments" ở 4 chỗ khiến không build được APK).

## Đợt sửa lỗi và bổ sung (bản 2.2)
- **Bảng Công cụ nổi không hiển thị**: nguyên nhân là tọa độ cửa sổ nổi tính theo màn hình trong khi hệ thống tính theo cửa sổ bàn phím, làm bảng bị đặt ra ngoài màn hình. Đã sửa tọa độ; thêm bước tự kiểm tra, nếu máy vẫn không hiển thị đúng thì tự chuyển sang hiện ngay dưới hàng trên.
- **Xem trước trong Tùy chỉnh nút Scan** nay đúng thứ tự thật: Công cụ nổi phía trên, hàng trên, khung camera / bàn phím, hàng dưới; chạm một nút trong xem trước để chọn chỉnh nút đó.
- **Chọn nút ở giữa không được**: các ô nút chỉ để hiển thị nên không còn chặn chạm; chạm vào giữa nút là chọn được (cả bảng chọn, danh sách và ô hướng dẫn).
- **Khoảng cách giữa các hàng**: 3 thanh mới (hàng trên ↔ bàn phím / camera, bàn phím / camera ↔ hàng dưới, giữa các hàng nút trong cùng khu vực), mặc định giữ đúng khoảng cách cũ.
- **Đồng bộ tùy chỉnh**:
  - Bàn phím nay lắng nghe thay đổi giao diện và cài đặt ngay cả khi đang hiện, không phải ẩn / mở lại.
  - Tùy chỉnh nút Scan tự động lưu (sau 0,35 giây hoặc khi thoát), không còn mất thay đổi nếu quên bấm Áp dụng.
  - Màn Cài đặt chính lưu ngay khi đổi công tắc hoặc ngừng gõ ô số (trước đây chỉ lưu khi thoát màn hình).

## Đợt xem trước chính xác (bản 2.3) - ĐÃ ĐƯỢC THAY THẾ ở bản 2.5 (xem bên dưới)
- **Xem trước ghim cố định**: ở Tùy chỉnh nút Scan, khung xem trước nay nằm cố định phía trên, danh sách tùy chỉnh cuộn bên dưới (Tùy chỉnh giao diện vốn đã ghim). Có nút PHÓNG TO / THU NHỎ khung xem trước.
- **Đồng bộ tức thì**: mỗi thay đổi cập nhật xem trước ngay trong cùng khung hình (gộp nhiều thay đổi liên tiếp khi kéo thanh trượt).
- **Khớp 100% với bàn phím thật**: trước đây xem trước là bản vẽ lại gần giống nên lệch (hàng phím bị giới hạn 44dp, thiếu hàng số, khung camera 50dp, hàng dưới mặc định...). Nay bản xem trước dùng đúng:
  - layout `keyboard_view.xml` của bàn phím thật,
  - bộ dựng nút (`ScanButtons.assemble`: kích thước, bo góc, ảnh riêng, khoảng cách hàng),
  - bộ dựng các hàng phím (`TypePanelBuilder`: hàng số, phím Space riêng, chiều cao hàng theo cài đặt),
  - hàm áp giao diện (`KbLook`: nền, chiều rộng, căn lề, nâng đáy) và hiệu ứng ánh sáng / chạm.
  Bàn phím thật cũng gọi lại cùng các hàm đó, nên không thể lệch nhau. Xem trước dựng ở bề rộng thật của màn hình rồi thu nhỏ đều.
- Xem trước nút Scan hiển thị cả bảng Công cụ nổi (nút Công cụ sáng lên), canh theo vị trí nút Công cụ như bàn phím thật. Chạm một nút trong xem trước để chọn chỉnh nút đó.

## Sửa lỗi build (2.3.1)
- ScannerKeyboardService.kt: khi chuyển bàn phím sang mã dựng chung, mình đã xóa nhầm các hàm finishComposing, handleDelete, type, typeChar, telexKey, toggleShift và khai báo keyBinder (lỗi "Unresolved reference"). Đã khôi phục từ bản gốc và đối chiếu lại toàn bộ lời gọi hàm.

## Đợt tách độc lập và ổn định (bản 2.4)
1. **Giao diện bàn phím**: bỏ hẳn mục "Phạm vi áp dụng" (kể cả "Cả hai bảng"). Bảng Scan và Bảng Bàn phím là hai hệ thống tùy chỉnh riêng (chọn bằng hai nút BẢNG SCAN / BẢNG BÀN PHÍM); mỗi bảng giữ đủ các tab và giá trị cũ (Phím, Nền, Chữ, Chạm, Sáng, Động, Bố cục; Space chỉ có ở Bàn phím). Thay đổi ở bảng nào chỉ áp dụng cho bảng đó.
2. **Ổn định ở Tùy chỉnh nút Scan**:
   - Khung xem trước có chiều cao CỐ ĐỊNH và tỉ lệ thu nhỏ cố định (chỉ thu thêm khi nội dung vượt khung), nên không nhảy và không đẩy vùng điều chỉnh khi đổi thông số.
   - Vùng điều chỉnh dùng ScrollView ổn định: không tự cuộn / trượt lên khi dựng lại nội dung hay khi thanh trượt nhận tiêu điểm; mọi lần dựng lại đều giữ nguyên vị trí cuộn.
   - Nếu dựng xem trước gặp lỗi, khung vẫn giữ chỗ và báo lý do thay vì biến mất.
3. **Bố cục chung tách thành 3 nhóm độc lập**: Hàng trên, Hàng dưới, Nhóm Công cụ, mỗi nhóm một bộ thông số riêng: số nút mỗi hàng (tối đa 10), chiều rộng / cao, thu phóng, bo góc, khoảng cách ngang, khoảng cách giữa các hàng, căn lề, căn theo cột (hàng trên / dưới), khoảng cách phía trên và phía dưới, dịch ngang; riêng Nhóm Công cụ có vị trí ngang (sát trái / theo nút / sát phải / giữa) và khoảng cách tới mép trên bàn phím. Có nút đặt lại riêng từng nhóm. Cài đặt bố cục cũ được tự chuyển sang bộ thông số mới, giao diện giữ nguyên.
4. (Đã thay ở 2.5: khung xem trước nay là bản mô phỏng nhẹ.)

## Bản 2.5: xem trước mô phỏng nhẹ + rà soát tổng thể mã
**Xem trước** (Tùy chỉnh nút Scan và Tùy chỉnh giao diện)
- Bỏ khung xem trước "khớp bàn phím thật" (mỗi lần chỉnh phải dựng lại cả layout bàn phím, dễ gây nhảy / giật). Thay bằng `KbSimView` (file `KbSim.kt`): MỘT View vẽ trực tiếp bằng Canvas theo đúng giá trị đang chỉnh (màu, bo góc, viền, khoảng cách, số nút mỗi hàng, căn lề, dịch ngang, bảng Công cụ nổi, phím Space riêng...). Kích thước khung CỐ ĐỊNH, đổi giá trị chỉ vẽ lại.
- Bỏ nút PHÓNG TO / THU NHỎ. Tỉ lệ vẽ cố định theo từng bảng (không đổi khi chỉnh).
- Hiệu ứng ánh sáng / chuyển động / chạm không có trong bản mô phỏng; chỉ chạy trên bàn phím thật.
- Chạm một nút trong mô phỏng Scan vẫn chọn nút đó để chỉnh.

**Mã đã gỡ (không còn dùng)**: `KbPreview`, `ScaledBox`, toàn bộ khối xem trước cũ của `ThemeRender` (`previewKeyboard`, `previewScan`, `previewKey`, `previewSpace`, `attachFx`...), `ScanButtons.buildStrip`, `ButtonLayoutActivity.areaNames`; 24 dòng import thừa; tài nguyên không dùng: nhóm style `Kb*` (6 style), màu `success`, `ic_check.xml`, `ic_trash.xml`.
**Gộp mã lặp**: 7 hàm dựng dòng màu / công tắc giống nhau ở ThemeActivity, DevOptions, ButtonLayoutActivity nay dùng chung `UiKit` (trong `Widgets.kt`).
**Ổn định / rò rỉ**: ScrollView ổn định (`StableScrollView`) cho cả màn Cài đặt chính; hướng dẫn nhanh chỉ dựng lại khi giao diện / bố cục thật sự đổi (trước đây dựng lại mỗi lần quay về màn hình, làm trang nhảy); danh sách giao diện giữ vị trí cuộn khi dựng lại; gỡ bộ hẹn giờ khi đóng màn hình (Cài đặt chính, Tùy chỉnh nút Scan, Xuất / Nhập); dừng lặp phím Xóa khi bàn phím ẩn.

## Bản 2.6: bảng chọn màu theo đặc tả `bảng_màu.txt`
Mọi bảng chọn màu trong ứng dụng (Giao diện: phím, nền, chữ, viền, ánh sáng...; Tùy chọn nhà phát triển) đều đi qua một hộp thoại duy nhất `ColorPickerDialog.show(...)`, nên được dựng lại ở đúng một chỗ (`ColorPickerDialog.kt`). Chữ ký hàm, cách gọi và hành vi Hủy / Chọn / xem trước trực tiếp giữ nguyên.
- **Bố cục**: thẻ rộng 284dp, bo 20dp, đệm 14dp; ô Bão hòa - Độ sáng cao 140dp bo 12dp; thanh Sắc độ cao 14dp bo 7dp; hàng dưới gồm chip xem trước 44x32dp, ô HEX và 4 màu mẫu tròn 21dp (#FF5A5F, #FFB020, #16C784, #2F80ED).
- **Tay cầm tròn 22dp** (viền trắng 3dp, viền mờ, bóng đổ): phình 1,28 lần khi nhấn (450 ms), chạm chỗ khác hoặc đổi từ HEX / màu mẫu thì lướt có độ nảy (550 ms); đang kéo (xa hơn 3dp) thì bám sát ngón tay. Các đường cong lò xo là đúng giá trị trong đặc tả: (.34, 1.45, .5, 1), (.34, 1.9, .5, 1), (.34, 1.8, .5, 1).
- **Chip xem trước**: chữ "Aa" tự đổi trắng / đen (#16151B) theo độ tương phản WCAG, chuyển màu 250 ms.
- **Ô HEX**: dấu # cố định bên trái, nhận 3 hoặc 6 chữ số (có hoặc không có #); gõ đủ 6 chữ số là cập nhật ngay; Enter hoặc rời ô thì chốt; mã sai thì ô rung 380 ms, viền đỏ và trả về màu hiện tại; khi lấy nét có viền màu nhấn và vòng sáng 3dp. Giữ nguyên sắc độ khi chọn màu xám / đen.
- **Màu mẫu**: nhún khi nhấn (0,9 lần, thả ra nảy 400 ms); màu đang chọn có vòng viền hiện ra (mờ dần 200 ms, nảy 400 ms).
- **Bàn phím / trợ năng**: phím mũi tên di chuyển tay cầm, giữ Shift đi 10 bước, Home / End về hai đầu; có mô tả và giá trị cho trình đọc màn hình (TalkBack có thể tăng / giảm Sắc độ và Độ trong suốt).
- **Giảm hiệu ứng**: nếu hệ thống tắt hoạt ảnh (thang thời lượng = 0) thì mọi chuyển động bị bỏ, giá trị đổi tức thì.
- **Giữ lại**: thanh Độ trong suốt (chỉ hiện khi chỗ gọi cần, cùng kiểu thanh Sắc độ), ô HEX nhận thêm AARRGGBB khi có độ trong suốt, rung nhẹ khi giá trị đổi, `askNumber(...)`.
- **Khác biệt so với đặc tả (do là ứng dụng Android)**: bỏ phần CSS / HTML; ứng dụng chỉ có bảng màu tối nên dùng giá trị của giao diện tối (nền thẻ = surface2, nền ô HEX = surface, chữ = text, mờ = muted, nhấn = accent); hiệu ứng "rê chuột phóng 1,15" không có trên cảm ứng; bảng 18 màu có sẵn trước đây được thay bằng 4 màu mẫu như đặc tả.

## Bản 2.7: chỉnh kích thước, bền dữ liệu "Created by", chọn loại mã, khóa chiều cao
1. **Kích thước bảng**: bản xem trước bàn phím (cả bảng Scan và Bàn phím) có bề ngang bằng 85% bề ngang màn hình, chiều dọc theo cùng tỉ lệ (khung xem trước cao hơn để đủ chỗ, vẫn cố định nên không nhảy). Bảng chọn màu rộng 85% màn hình, ô Bão hòa - Độ sáng cao theo đúng tỉ lệ 284 : 140 của thiết kế gốc.
2. **"Created by" không còn mất nội dung**: ghi đồng bộ (`commit`) thay vì `apply`; đọc dữ liệu không còn quay về mặc định chỉ vì một trường hỏng (vẫn giữ lại nội dung chữ); mỗi thay đổi áp lên dữ liệu ĐÃ LƯU (không ghi đè bằng bản nhớ tạm cũ, ví dụ sau khi nhập từ Xuất / Nhập); ẩn rồi mở lại bảng nhà phát triển luôn dựng lại từ dữ liệu đã lưu; hộp nhập nội dung chỉ bỏ thay đổi khi bấm "Hủy" (chạm ra ngoài, Back, nút Xong đều lưu). Giới hạn nội dung nâng lên 200 ký tự.
3. **Loại mã được quét**: mục "LOẠI MÃ ĐƯỢC QUÉT" trong Cài đặt, 13 loại (QR, Code 128, Code 39, Code 93, EAN-13, EAN-8, UPC-A, UPC-E, ITF, Codabar, Data Matrix, PDF417, Aztec), mỗi loại một công tắc, luôn giữ ít nhất một loại. Bật đủ 13 loại thì bộ quét giữ đúng cấu hình mặc định như cũ; đổi lựa chọn thì bộ quét được tạo lại ở khung hình kế tiếp. Có trong Xuất / Nhập cài đặt (`scanFormats`).
4. **Chiều cao bảng**: hàng trên cùng của bàn phím nay gồm giá trị px, thanh kéo, biểu tượng khóa. px cập nhật liên tục khi kéo; nhấn đúp vào px mở bàn phím số nhỏ nổi để nhập chính xác (không dùng ô nhập chữ vì bàn phím này chính là bộ gõ). Khóa riêng cho bảng Scan (`lockScanH`) và bảng Bàn phím (`lockKbH`), có trong Xuất / Nhập. Bảng Scan hiển thị chiều cao khung camera, bảng Bàn phím hiển thị tổng chiều cao các hàng phím. Bảng Clipboard giữ nguyên (không có px và khóa).
5. **Căn hàng trong Tùy chỉnh nút Scan**: nguyên nhân lệch là hàng chip căn theo đường cơ sở chữ nên ô có chữ xuống dòng ("Nhóm công cụ", "Cách đều") bị đẩy thấp. Đã tắt căn theo đường cơ sở, căn giữa theo chiều dọc, giới hạn 2 dòng và thu nhỏ chữ ở hàng 5 ô. Áp dụng luôn cho các hàng chip ở Giao diện và Nhà phát triển.

Chưa biên dịch trong môi trường soạn thảo (không có Android SDK): hãy build bằng GitHub Actions.

## Lưu ý
- Hàng trên có thêm nút Clipboard (danh sách yêu cầu không nhắc, nhưng bỏ đi sẽ mất chức năng hiện có).
- Phiên bản này chưa được biên dịch hay chạy thử trong môi trường soạn thảo (không có Android SDK). Hãy build bằng GitHub Actions và thử các mục ở trên.

## Bản 2.7.1: tinh chỉnh thanh kéo chiều cao
- Thanh kéo dài thêm 25% (52dp lên 65dp) và nằm đúng GIỮA bàn phím: hai bên (ô px và nút khóa) chiếm đúng 52dp mỗi bên.
- Ô hiển thị px thu nhỏ khoảng 30% (43x14dp, chữ 7sp) và bàn phím số nhập chiều cao thu nhỏ khoảng 30%.

## Bản 2.8
- **Rung khi kéo chiều cao**: rung nhẹ mỗi khi giá trị đổi thêm ~3dp (theo công tắc và cường độ trong mục "Rung khi chạm / gõ phím"), cũng rung khi nhập px xong.
- **Bảng Clipboard** có đủ px, nhấn đúp nhập, khóa riêng (`lockClipH`, có trong Xuất / Nhập). Giờ cả 3 bảng đều dùng chung hàng điều khiển; px của Clipboard là chiều cao vùng danh sách.
- **Cài đặt**: hai mục "Loại mã được quét" và "Âm thanh gõ phím" có mũi tên thu gọn / mở rộng (nhớ trạng thái; khi thu gọn hiện tóm tắt, vd "Đang bật 13/13 loại").
- **Hai cột đối xứng**: các loại mã thành lưới 2 cột (tên + công tắc, mô tả ngắn bên dưới, mô tả đã rút gọn); các kiểu âm thanh cũng 2 cột. Số lẻ thì cột phải để ô trống nên hai cột luôn bằng nhau. Mọi chức năng giữ nguyên.

## Bản 2.9
- **Xem văn bản Clipboard**: chữ trong bảng xem giờ chọn được (giữ vào chữ, kéo hai mốc để chọn đoạn tùy ý, dùng thanh công cụ nổi để Sao chép). Nút "Sao chép" của bảng chỉ chép đoạn đang chọn; không chọn gì thì chép cả nội dung như trước.
- **Thống nhất chiều cao 3 bảng**: trước đây px của Scan = khung camera, Bàn phím = 5 hàng phím, Clipboard = vùng danh sách, nên cùng số nhưng bảng cao thấp khác nhau (phần cố định xung quanh khác nhau). Nay giá trị px là TỔNG chiều cao thực tế của bàn phím, đo trực tiếp từ mép dưới đến mép trên, và cập nhật theo layout thật. Nhập một số thì phần cố định được trừ đi rồi phần còn lại giao cho bảng đang hiện, nên cùng số thì cả ba bảng cao bằng nhau. Khoảng cho phép trong bàn phím số nhập là tổng (phần cố định + giới hạn của bảng). Bàn phím chia đều và rải phần dư 1px để tổng đúng từng px. Cách lưu và giới hạn của từng bảng giữ nguyên.

## Bản 2.9.1
- **Chọn chữ ở bảng xem văn bản Clipboard**: cách dùng chọn chữ của hệ thống (`setTextIsSelectable`) không hiện hai mốc và thanh công cụ trong cửa sổ phụ của bộ gõ. Đã thay bằng `SelectTextView`, tự vẽ vùng chọn và hai mốc kéo được ngay trong view: giữ vào chữ để chọn một từ (kéo tiếp để mở rộng), kéo mốc trái / phải để chỉnh đoạn tùy ý (mốc có thể vượt qua nhau, tự cuộn khi kéo sát mép), chạm ra chỗ khác để bỏ chọn; vuốt nhanh vẫn cuộn bình thường. Có thêm nút "Chọn hết" và "Bỏ chọn". "Sao chép" chép đoạn đang chọn, không chọn thì chép cả nội dung.

## 2.10 — Cài đặt & giao diện gốc mới
Lấy từ 2 file xuất (SPX-caidat-20261202-1325, SPX-giaodien-20261202-1324) làm mặc định của ứng dụng:
- Cài đặt: chống trùng 800ms, trễ quét 200ms, rung 80ms, trễ Enter 40ms, cao camera 214dp, cao hàng phím 54dp, cao Clipboard 225dp, âm phím kiểu 3 âm lượng 30%, khóa cả 3 chiều cao, loại mã quét mặc định: QR + Code 128 + Aztec.
- Bố cục nút SCAN: cột trên/dưới/công cụ theo bản xuất (thứ tự dưới: cam, flash, keepOn, dim, enter, del).
- "Created by": văn bản, màu, hiệu ứng (anim 12, sáng quét) theo bản xuất.
- Giao diện "Giao diện 1 (gốc)" gồm 2 bảng Scan/Bàn phím riêng và phím Space có ảnh "SPX" (res/raw/default_space.jpg).
- Áp dụng khi cài mới, chưa lưu giao diện, hoặc bấm "Khôi phục mặc định". Máy đã cài giữ giá trị đang lưu.

## 2.10.1
- Ba khóa chiều cao (Scan, Bàn phím, Clipboard) mặc định TẮT.
- Chiều cao mặc định đồng bộ cho cả 3 bảng: tổng 1250 px (đo từ mép dưới đến mép trên). Cài mới, mỗi bảng tự đặt về mức này một lần khi hiện lần đầu; "Khôi phục mặc định" bàn phím cũng xóa giá trị cũ để về 1250 px. Máy đã lưu chiều cao thì giữ nguyên.
- Nếu màn hình quá nhỏ/lớn khiến 1250 px vượt giới hạn kéo của bảng thì tự giới hạn ở mức tối đa/tối thiểu.

## 2.11.0: thanh dock đèn rọi cho Hàng trên, Hàng dưới và nhóm Công cụ
- **Mới `Dock.kt`**: `DockStyle` (cấu hình), `DockLook` (màu suy ra từ giao diện), `DockPaint` (bộ vẽ kính, đèn rọi, nhãn dùng chung cho bàn phím thật, xem trước và hướng dẫn), `DockDrawable` (lớp nền có hoạt ảnh).
- Mỗi khu vực là một thanh kính; đèn rọi (vệt sáng, chùm sáng, quầng sàn) sáng ở mọi nút đang bật / đang chọn: chế độ Quét / Gõ phím / Clipboard, Camera, Flash, Luôn sáng, Giảm sáng, Tự Enter, Âm thanh, nút Công cụ khi bảng đang mở, ô âm thanh đang dùng trong dải chọn nhanh. Bám trực tiếp `isSelected` do `updateUi()` đặt nên không có trạng thái thứ hai.
- Hai kiểu đèn: "Tắt rồi sáng" (đèn cũ mờ dần, đèn mới sáng và bung ra) và "Trượt" (một đèn trượt, đường cong Nảy / Êm / Tức thì). Biểu tượng đổi từ xám sang màu nhấn có quầng sáng; nhãn ngắn dưới biểu tượng (luôn hiện / nút đang sáng / ẩn); ánh sáng nhẹ đi theo ngón tay; nút hành động (Xóa, Enter, Cài đặt...) sáng thoáng khi chạm.
- **Màn hình riêng `DockActivity`** (lối vào là nút "TÙY CHỈNH HIỆU ỨNG DOCK" nằm trong **Tùy chọn cho nhà phát triển**, mục ẩn: nhấn liên tiếp 5 lần vào logo SPX để mở / ẩn; không còn thẻ riêng ở màn hình cài đặt chính): xem trước ghim phía trên, ba tab theo nhóm, mỗi nhóm có nút LƯU VÀ ÁP DỤNG riêng (chỉ ghi phần dock của nhóm đó, đọc lại bố cục mới nhất nên không đụng bố cục / kích thước / ảnh nút), HỦY THAY ĐỔI, ĐẶT LẠI MẶC ĐỊNH; có nút lưu cả ba nhóm; thoát khi còn thay đổi chưa lưu thì hỏi. Tùy chỉnh nút Scan không còn phần dock, và "Đặt lại nhóm này" ở đó giữ nguyên dock.
- **Tùy chỉnh riêng từng nhóm**: bật / tắt, hình dạng, cạnh phát sáng, nhãn, hiệu ứng đổi biểu tượng, kiểu đèn, đường cong, thời gian, vệt / chùm / quầng, cường độ, độ đậm kính, màu đèn (theo giao diện hoặc riêng), sáng theo ngón tay, sáng thoáng khi chạm, đặt lại dock.
- Cấu hình nằm trong `AreaStyle.dock` nên tự đi theo lưu / đọc, Xuất / Nhập `.spx`, mã QR. Bố cục cũ chưa có dock đọc được bình thường (dùng mặc định của khu vực).
- **Giữ nguyên chức năng**: nút vẫn là các `ImageView` cũ với đúng thao tác (chạm, giữ lâu xem hướng dẫn, giữ để xóa nhanh dần), bố cục, ảnh PNG riêng, hiệu ứng chạm / ánh sáng của giao diện đều còn. Tắt dock ở một nhóm thì nhóm đó trở lại đúng kiểu nút cũ. Nút dùng ảnh PNG riêng giữ nguyên ảnh (không đổi màu, không nhãn).
- Xem trước mô phỏng (`KbSim`) và Hướng dẫn nhanh (mục mới "Thanh dock đèn rọi") vẽ bằng cùng bộ vẽ `DockPaint`.
- Hệ thống tắt hoạt ảnh (thang thời lượng 0) thì dock chuyển trạng thái tức thì. Hoạt ảnh chỉ chạy khi có thay đổi, không tốn pin lúc nghỉ.
- Không sửa: `BarcodeAnalyzer`, `ScanOverlayView`, `onCode()`, `KeySound`, `TelexEngine`, `ClipStore`, `App`.
- Phiên bản 2.11.0 (versionCode 17).
- **Mặc định TẮT dock ở cả ba nhóm**: cài mới, nâng cấp từ bản cũ và "Đặt lại mặc định" đều giữ nguyên kiểu nút cũ; chỉ khi bật trong Tùy chọn cho nhà phát triển › Tùy chỉnh hiệu ứng dock thì nhóm đó mới dùng dock.

## 2.11.1
- **Luôn mở ở bàn phím**: mỗi lần cửa sổ bàn phím hiện ra đều vào bảng GÕ PHÍM, không nhớ bảng Quét / Clipboard của lần dùng trước (`mode` mặc định 1; `onWindowShown` đưa về 1). Chuyển sang ô nhập khác mà bàn phím không ẩn thì không bị đổi bảng, nên đang quét liên tục vẫn giữ chế độ Quét. Camera không tự bật khi mở bàn phím.
- **Bánh răng Cài đặt hỏi xác nhận**: bấm biểu tượng bánh răng hiện hộp "Mở cài đặt?" (Hủy / Mở cài đặt), đồng ý mới ẩn bàn phím và mở cài đặt. Hộp là cửa sổ phụ của bàn phím (`ConfirmDialog.kt`, cùng cách dựng với `HeightKeypad`), tự đóng khi bàn phím ẩn.
- **Nhóm Công cụ nằm TRÊN Hàng trên**: bảng nổi vẫn đặt phía trên bàn phím; phương án dự phòng (máy không cho cửa sổ nổi) trước đây chèn DƯỚI hàng trên, nay chèn TRÊN hàng trên và canh theo nút Công cụ bằng cùng hàm `toolsPanelX` với bảng nổi và bản xem trước.
- **Xem văn bản Clipboard**: giữ vào chữ rồi kéo để mở rộng vùng chọn từng ký tự, mỗi ký tự mới đi qua rung nhẹ một nhịp (theo công tắc và cường độ "rung khi chạm / gõ phím"; giãn nhịp khi kéo rất nhanh); kéo hai mốc cũng rung theo từng ký tự.
- Phiên bản 2.11.1 (versionCode 18).

## 2.11.2: sửa lỗi quét xong bị nhảy về bảng bàn phím
- **Nguyên nhân**: ở 2.11.1, mỗi lần cửa sổ bàn phím hiện lại đều bị đưa về bảng GÕ PHÍM. Sau mỗi lần quét, mã được nhập kèm Enter nên bàn phím ẩn rồi hiện lại, dẫn đến bảng Scan bị thay bằng bảng bàn phím.
- **Sửa**: bàn phím ẩn / hiện thoáng qua thì GIỮ NGUYÊN bảng đang dùng (như bản gốc), quét liên tục không bị gián đoạn.
- **Chỉ về bảng GÕ PHÍM khi đã không dùng hẳn ứng dụng**: tắt màn hình, chuyển sang ứng dụng khác (đổi gói ứng dụng của ô nhập), hoặc bàn phím ẩn quá 60 giây (`AWAY_RESET_MS`). Mở lại sau đó luôn vào bảng bàn phím, không nhớ Quét / Clipboard.
- Phiên bản 2.11.2 (versionCode 19).

## 2.11.3: tách `ScannerKeyboardService` thành các lớp nhỏ (chỉ đổi cấu trúc, không đổi hành vi)
`ScannerKeyboardService.kt` giảm từ 1.622 xuống khoảng 1.100 dòng. Ba nhóm chức năng được chuyển NGUYÊN VĂN sang file riêng, mỗi nhóm giao tiếp với service qua một interface `Host` nhỏ:
- **`ScanController.kt`**: camera (CameraX 1.280x720, `KEEP_ONLY_LATEST`), `onCode()` (chống trùng, độ trễ sau quét, gửi Enter), bíp / rung, tự tắt camera khi rảnh. Logic quét, thứ tự thao tác và mọi giá trị độ nhạy giữ nguyên từng dòng.
- **`ClipController.kt`**: thu nội dung sao chép vào kho, dán một / nhiều mục, sao chép ngược lên khay nhớ tạm, mở bảng xem (`ClipViewer`). Bảng danh sách `ClipPanel` (giao diện) vẫn do service dựng.
- **`HeightController.kt`**: thanh kéo chiều cao, hiển thị px, nhấn đúp để nhập, khóa riêng từng bảng, chiều cao mặc định 1250 px. Hằng số `CLIP_MIN` / `CLIP_MAX` / `KEY_ROW_MIN` / `KEY_ROW_MAX` nay nằm trong `HeightController`.
- Service giữ: vòng đời bàn phím, giao diện / dock, bảng Công cụ nổi, gõ phím (Telex, phím Space), tìm kiếm Clipboard. Còn có thể tách tiếp bảng Công cụ và phần gõ phím ở lần sau.
- Dọn 21 import không còn dùng. Phiên bản 2.11.3 (versionCode 20).
- **Chưa biên dịch trong môi trường soạn thảo** (không có Android SDK): hãy build bằng GitHub Actions và thử: quét liên tục, dán / sao chép Clipboard, kéo / khóa / nhập chiều cao ở cả 3 bảng.

## 2.11.4: tách tiếp nhóm Công cụ và bảng Gõ phím (chỉ đổi cấu trúc, không đổi hành vi)
`ScannerKeyboardService.kt` giảm từ khoảng 1.100 xuống khoảng 770 dòng (từ 1.622 ở bản 2.11.2). Hai nhóm nữa được chuyển NGUYÊN VĂN sang file riêng, cùng cách giao tiếp qua interface `Host`:
- **`ToolsController.kt`**: nhóm Công cụ nổi (PopupWindow + phương án dự phòng chèn trong bàn phím), kiểm tra bảng nổi có hiện đúng không, hoạt ảnh mở / thu, danh sách nút và dải chọn nhanh âm thanh. Bố cục nút, kiểu giao diện và dock vẫn do service giữ.
- **`TypingController.kt`**: dựng bảng Gõ phím, gõ chữ / ký hiệu, Telex (`TelexEngine`), Shift / CAPS, phím Xóa, Enter và phím Space (vuốt ngang dịch con trỏ). Nhập từ khóa tìm kiếm Clipboard bằng bàn phím vẫn do service giữ (qua `searchAppend` / `searchBackspace` / `endSearch`).
- Biến tên `inline` được đổi thành `isInline` vì là từ khóa mềm của Kotlin.
- Service giờ gồm: vòng đời, dựng giao diện, bố cục nút Scan, dock, hiệu ứng chạm, hoạt động giữa các controller (xem mục "KẾT NỐI VỚI CÁC CONTROLLER"). Phiên bản 2.11.4 (versionCode 21).
- **Chưa biên dịch trong môi trường soạn thảo**: hãy build bằng GitHub Actions và thử gõ Telex (kể cả xóa lùi), Shift / CAPS, đổi bảng ký hiệu, vuốt phím Space, mở / thu nhóm Công cụ, chọn nhanh âm thanh, tìm kiếm trong Clipboard bằng bàn phím.

## 2.12.0: gõ Telex biết nhận diện Việt - Anh và thanh gợi ý từ (giai đoạn 1)
Bảng Gõ phím nay hiểu ý định nhập thay vì chỉ đổi ký tự. Toàn bộ xử lý chạy trên máy, không cần mạng.
- **Nhận diện Việt - Anh theo từng từ** (`LanguageDetector.kt`, `VnSyllable.kt`). Mỗi lần thêm / xóa phím, từ đang soạn được tính lại từ chuỗi phím thô: nếu kết quả Telex không thể là âm tiết tiếng Việt (kiểm tra phụ âm đầu, nguyên âm, phụ âm cuối, dấu thanh) thì giữ nguyên chuỗi gõ. Nhờ vậy `settings`, `software`, `design`, `keyboard`, `office`, `gaming`... không còn bị Telex làm sai (trước đây `settings` ra `settíng`). Khi cả hai cách hiểu đều hợp lệ (car / cả, this / thí, theme / thêm) thì so điểm theo tần suất từ, ngôn ngữ của từ đứng trước và kiểu gõ; gần hòa thì giữ nguyên chuỗi gõ, cách hiểu còn lại được đưa vào thanh gợi ý.
- **Quản lý từ đang soạn** (`CompositionManager.kt`): tách rõ chuỗi phím thô, chữ hiển thị và trạng thái ngôn ngữ; xóa lùi và đổi dấu khi từ còn mở luôn nhất quán. `ContextTracker.kt` giữ một đoạn đuôi ngắn trong bộ nhớ để biết các từ đứng trước (không ghi ra bộ nhớ lâu dài).
- **Thanh gợi ý 3 ô** phía trên bảng Gõ phím (`SuggestionBar.kt`, `SuggestionEngine.kt`): ô giữa là gợi ý khả năng cao nhất. Gồm hoàn thiện từ đang gõ, biến thể dấu (Tooi → Tôi, Tối, Tới), dự đoán từ tiếp theo theo ngữ cảnh (cả Việt, Anh và chéo ngôn ngữ, ví dụ "tôi đang làm" → việc, project, báo) và cách hiểu thay thế. Chọn gợi ý thay đúng từ đang soạn rồi thêm dấu cách, không thêm khoảng trắng nếu con trỏ đang ở giữa câu; không nhân đôi hay mất chữ. Chiều cao thanh cố định nên không nhảy.
- **Từ điển khởi đầu** trong `assets/lex/` (`vi_words.txt` ~1.000 âm tiết, `en_words.txt` ~700 từ, `bigrams.txt` ~180 dòng). Đây là bộ dữ liệu nhỏ do mình soạn; có thể thay bằng danh sách lớn hơn cùng định dạng (xem chú thích đầu mỗi file) mà không phải sửa mã. Từ điển nạp ở luồng nền, trong lúc chờ bộ gõ vẫn chạy (chỉ dựa vào quy tắc âm vị).
- **Riêng tư**: ô mật khẩu không soạn Telex, không gợi ý; ô yêu cầu không gợi ý được tôn trọng; không lưu nội dung gõ để học. Giai đoạn này chưa có từ điển cá nhân và chưa tự sửa lỗi.
- **Cài đặt** (mục mới "GÕ TIẾNG VIỆT VÀ GỢI Ý TỪ"): bật / tắt thanh gợi ý; bật / tắt tự nhận diện Việt - Anh (tắt = luôn chuyển Telex như bản cũ).
- **Bộ test JUnit** (`app/src/test/...`, chạy bằng `gradle testDebugUnitTest`, đã thêm vào CI, test lỗi không chặn việc build APK): Telex, tiếng Anh, song ngữ (11 câu), vòng tròn cho toàn bộ từ điển, hoàn thiện / dự đoán từ, bố cục 3 ô, xóa lùi, ngữ cảnh.
- Lưu ý ví dụ trong bản mô tả: `Cam own` → `Cảm ơn` và `dang` → `đang` cần phím dấu (`Camr`, `ddang`) khi gõ Telex; trường hợp thiếu dấu thuộc phần tự sửa lỗi của giai đoạn sau (thanh gợi ý đã đưa ra các biến thể có dấu).
- Phiên bản 2.12.0 (versionCode 22). **Chưa biên dịch trong môi trường soạn thảo**: thuật toán đã được chạy thử bằng bản nguyên mẫu Python với cùng dữ liệu (34/34 câu mẫu đạt) rồi chuyển sang Kotlin; hãy build bằng GitHub Actions và xem báo cáo test.

## 2.13.0: tự sửa lỗi có kiểm soát, từ điển cá nhân và học thói quen (giai đoạn 2)
- **Tự sửa lỗi 3 mức tin cậy** (`AutoCorrectEngine.kt`). Chỉ xét khi bạn chốt từ bằng dấu cách hoặc dấu câu (không bao giờ sửa giữa chừng).
  - **Mức 1, tự sửa:** đảo hai chữ cạnh nhau (teh → the, hte → the); nhầm phím kề bên trên bàn phím QWERTY ở từ đủ dài (meetinf → meeting); thiếu hoặc thừa một chữ ở GIỮA một từ dài từ 7 chữ trở lên (keybord → keyboard); gõ thiếu dấu tiếng Việt khi chỉ có một cách hiểu hoặc ngữ cảnh áp đảo (dang → đang, khong → không). Ứng viên phải duy nhất (hoặc áp đảo) và từ đích đủ phổ biến.
  - **Mức 2, chỉ gợi ý:** với từ chưa biết, thanh gợi ý hiện ô "chữ đã gõ" trong ngoặc kép bên trái cùng hai đề xuất sửa; không đổi gì cho đến khi bạn chạm. Chạm vào ô "chữ đã gõ" để giữ nguyên và thêm từ vào từ điển cá nhân.
  - **Mức 3, giữ nguyên:** từ có trong từ điển (Việt, Anh, cá nhân), dạng biến cách của từ quen (meetings, friends, softwares), tên riêng giữa câu, chữ viết tắt (NASA), chuỗi có số / ký hiệu, từ có cách hiểu Việt - Anh còn mơ hồ, từ bạn đã hoàn tác một lần, và mọi từ không đủ chắc chắn.
- **Hoàn tác tự sửa:** bấm Xóa lùi ngay sau khi bị tự sửa để khôi phục đúng chữ bạn đã gõ (giữ nguyên dấu cách / dấu câu đi kèm, không nhảy con trỏ); từ đó sẽ không bị tự sửa nữa. Gõ bất kỳ phím nào khác thì không hoàn tác được nữa.
- **Từ điển cá nhân và học thói quen** (`UserModel.kt`, `UserDataStore.kt`). Học từ bạn hay dùng và các cặp từ hay đi liền nhau; gợi ý nghiêng dần theo thói quen (một cặp từ mới xuất hiện ở ô thứ ba sau khoảng 3 lần, lên ô thứ hai sau khoảng 5 lần, lên đầu sau khoảng 8 lần, nên không lấn át gợi ý gốc quá sớm). Từ chưa có trong từ điển gốc thành "từ quen" sau 3 lần gõ hoặc khi bạn chủ động thêm; từ quen không bao giờ bị tự sửa và được gợi ý hoàn thiện.
- **Quyền riêng tư:** dữ liệu chỉ nằm trong bộ nhớ riêng của ứng dụng (không sao lưu, không gửi đi). Chỉ lưu số lần dùng từng từ / từng cặp từ, không lưu văn bản; chỉ nhận từ gồm toàn chữ cái dài 2 đến 24 ký tự (không nhận số, email, đường dẫn, mã). Không học (và không tự sửa) trong ô mật khẩu, email, đường dẫn, ô số / điện thoại / ngày giờ, và ô yêu cầu không cá nhân hóa (ví dụ tab ẩn danh của trình duyệt). Có giới hạn dung lượng (3.000 từ, 8.000 cặp) và số đếm giảm dần theo thời gian. Ghi file ở luồng nền, qua file tạm rồi đổi tên.
- **Cài đặt** (mục "GÕ TIẾNG VIỆT VÀ GỢI Ý TỪ"): công tắc Tự sửa lỗi gõ, Tự thêm dấu tiếng Việt, Học thói quen gõ; nút "Từ điển cá nhân: xem / xóa từ" (chọn nhiều từ để xóa) và "Xóa toàn bộ dữ liệu đã học". Mặc định cả ba công tắc đều BẬT; tắt "Học thói quen" thì ngừng học nhưng dữ liệu cũ giữ nguyên đến khi bạn xóa.
- **Từ điển tiếng Anh** mở rộng từ ~650 lên ~1.350 từ để giảm nguy cơ sửa nhầm. Đây vẫn là bộ dữ liệu nhỏ: càng nhiều từ hợp lệ trong từ điển thì tự sửa càng an toàn (xem mục dưới).
- **Test mới** (JUnit): `AutoCorrectTest` (ca phải sửa, ca không được sửa, quét 113 từ ngoài từ điển để chặn sửa nhầm, hoàn tác), `UserModelTest` (học, từ quen, giới hạn dung lượng, lưu / nạp, dữ liệu hỏng, chính sách riêng tư, thói quen nâng dần gợi ý, từ cá nhân), bổ sung vào `SuggestionEngineTest` (ô "giữ nguyên").
- Phiên bản 2.13.0 (versionCode 23). **Chưa biên dịch trong môi trường soạn thảo**; thuật toán đã được chạy thử bằng bản nguyên mẫu Python với cùng dữ liệu rồi chuyển sang Kotlin.
- Hạn chế đã biết: tự sửa lỗi gõ chỉ áp cho từ tiếng Anh (chưa sửa lỗi gõ tiếng Việt ngoài việc thêm dấu); lỗi sai dấu thanh hợp lệ (tối / tồi) vẫn chỉ hiện ở thanh gợi ý vì không thể biết ý người gõ; chế độ gõ tiếng Anh (tắt nút VN) chưa có hoàn thiện từ và tự sửa.

## 2.14.0: sửa lỗi gõ tiếng Việt, sửa dấu thanh theo ngữ cảnh, hoàn thiện từ và tự sửa ở chế độ tiếng Anh
- **Sửa lỗi gõ tiếng Việt** (`AutoCorrectEngine.evaluateVi`). CHỈ sửa khi chuỗi gõ không thể là một âm tiết tiếng Việt hợp lệ, nên không bao giờ đụng vào từ hợp lệ, tên riêng hay từ hiếm. Cần có dấu hiệu đang gõ tiếng Việt (có phím Telex, hoặc từ đứng trước là tiếng Việt). Các lỗi được xử lý:
  - gõ nhầm dấu thanh với phụ âm cuối c / ch / p / t, vì dấu huyền, hỏi, ngã không đi với các phụ âm này (hocx → học);
  - thiếu phím dấu mũ / móc (biets → biết, duocj → được);
  - thừa hoặc thiếu một chữ ở giữa từ (khongg → không, tienng → tiếng), đảo hai chữ, nhầm phím kề bên.
  Từ đích phải phổ biến và duy nhất (hoặc áp đảo); các ca mơ hồ (thatf → thạt / thất, ddatf → đất / đạt) được giữ nguyên và chỉ hiện đề xuất trên thanh gợi ý (ô chữ đã gõ trong ngoặc kép bên trái cùng hai đề xuất tiếng Việt). Nếu người gõ đã chủ động chọn dấu thanh thì không đổi sang từ khác dấu.
- **Sửa dấu thanh theo ngữ cảnh** (tối / tồi). Khi từ vừa gõ là từ hợp lệ nhưng một từ khác dấu nằm trong nhóm từ hay đứng sau từ trước (hạng 1 đến 3) còn từ vừa gõ thì không, thanh gợi ý hiện ô "↩ từ-đúng" bên trái sau khi bạn gõ dấu cách; chạm vào để thay từ vừa gõ (giữ nguyên dấu cách, không thay nếu từ dính dấu câu). Luôn chỉ là gợi ý. Có công tắc "Tự sửa dấu thanh theo ngữ cảnh" (mặc định TẮT) để tự sửa khi bằng chứng rất mạnh: từ đúng ở hạng 1 hoặc 2 và phổ biến hơn rõ rệt, hoặc bạn đã gõ cặp từ đó nhiều lần. Có hoàn tác bằng Xóa lùi như các lần tự sửa khác.
- **Chế độ tiếng Anh (tắt nút VN)** nay cũng có hoàn thiện từ, thanh gợi ý, tự sửa lỗi gõ và học từ. Chữ cái đi qua bộ soạn từ như chế độ Việt nhưng không áp Telex, không gợi ý từ tiếng Việt, không tự thêm dấu hay sửa lỗi gõ tiếng Việt. Chỉ bật khi gợi ý hoặc tự sửa đang bật và ô nhập cho phép gợi ý (ô dòng lệnh, ô mật khẩu vẫn gõ thẳng từng ký tự như cũ).
- **Sửa lỗi nhận diện ngôn ngữ:** từ tiếng Anh đã biết mà cách hiểu Telex không phải âm tiết tiếng Việt hoàn chỉnh (wrong → "ửong") luôn được giữ nguyên, kể cả khi từ đứng trước là tiếng Việt.
- **Dữ liệu:** thêm khoảng 100 dòng từ đi liền nhau tiếng Việt (`bigrams.txt` nay 283 dòng) cho gợi ý từ tiếp theo và sửa dấu thanh.
- **Đo thử trên bản nguyên mẫu** (lỗi gõ tổng hợp sinh từ chính từ điển; 0 từ Việt hoặc Anh hợp lệ bị sửa nhầm): nhầm dấu với phụ âm cuối sửa đúng 147 / 228 ca, 0 sai đích; thừa chữ 79 / 108, 0 sai đích; thiếu chữ 31 / 150, 0 sai đích; đảo chữ 128 / 223, 1 sai đích; nhầm phím kề 61 / 121, 2 sai đích; phần còn lại giữ nguyên (chỉ gợi ý). Cố vấn dấu thanh bắt 69 % ca sai dấu tổng hợp ở chế độ gợi ý, 0 ca sai đích; ở 3.000 cặp từ ngẫu nhiên hợp lệ chỉ 9 ca bị gợi ý (0,3 %), và 3 ca ở chế độ tự sửa. Dữ liệu từ điển còn nhỏ nên hiệu quả thực tế sẽ thay đổi theo ngữ cảnh.
- **Test mới:** thêm vào `AutoCorrectTest` (sửa lỗi gõ Việt, ca mơ hồ, chế độ Anh, cố vấn dấu thanh ở hai mức, bằng chứng từ thói quen, tên riêng), `SuggestionEngineTest` (chế độ Anh, đề xuất sửa lỗi gõ Việt, ô sửa lại từ vừa gõ), `LanguageDetectorTest` (wrong).
- Phiên bản 2.14.0 (versionCode 24). **Chưa biên dịch trong môi trường soạn thảo**; thuật toán đã chạy thử bằng bản nguyên mẫu Python rồi chuyển sang Kotlin.
