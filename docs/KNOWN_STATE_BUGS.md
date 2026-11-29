# Known state bugs — sổ lỗi nhỏ cần sửa

Ghi nhận: **29/11/2026**. Đợt rà code sau lỗi Settings → Lịch sử nghe → Back nháy khối xin quyền.

**Trạng thái chung: OPEN / CODE_REVIEW_ONLY.** Đây là các lỗi logic hoặc nguy cơ suy ra từ code, chưa tái hiện từng case trên emulator/máy thật và chưa có regression test cho các case bên dưới. Không đánh dấu đã fix chỉ vì build/lint hoặc test luồng bình thường đã qua.

## Mốc code và cách dùng

- Rà working tree `codex/feat-enhance-ux`, nền `main` **`3281d2d19f247ae22f239fd841181cc3234c297b`**, gồm phần UX1 chưa commit/push tại lúc rà.
- **SB-003 và SB-004 chỉ áp dụng phần UX1 chưa nằm trên main tại mốc này.** Việc lưu báo cáo lên main không có nghĩa đã đưa code UX1 lên main. Các mục còn lại có đường code liên quan trên main; cần tái hiện trước khi kết luận runtime.
- Giữ nguyên mã `SB-001`…`SB-005` khi sửa; tìm theo mã hoặc tên hàm vì số dòng có thể đổi. Không dùng mã `UXxx` để tránh trùng báo cáo UX trước đó.
- Khi nhận sửa: ghi người xử lý, bước tái hiện thực tế và môi trường; thêm regression test phù hợp. Khi hoàn tất: đổi trạng thái thành `FIXED`, điền commit/PR và kết quả kiểm tra. Nếu không tái hiện được, ghi `NEEDS_REPRO` cùng điều kiện đã thử; không xóa mục.
- Ưu tiên **SB-001 → SB-002** trước. P2 ở đây là lỗi ảnh hưởng một luồng cụ thể, chưa có bằng chứng mất toàn bộ dữ liệu hoặc crash diện rộng.

| Mã | Gợi nhớ | Phạm vi | Trạng thái |
|---|---|---|---|
| SB-001 | Search chết job rồi quay loading mãi | Main + UX1 | OPEN — cần tái hiện lỗi đọc |
| SB-002 | Thả thanh tua lên nhầm bài mới | Main + UX1 | OPEN — cần tái hiện chuyển bài khi kéo |
| SB-003 | Undo kéo ngược thứ tự Shuffle mới | Chỉ UX1 tại mốc rà | OPEN — cần tái hiện đổi Shuffle giữa Remove/Undo |
| SB-004 | Bài đã phát được nhưng lỗi cũ còn | Chỉ UX1 tại mốc rà | OPEN — cần tái hiện phục hồi playback |
| SB-005 | Theme mặc định lóe trước theme đã lưu | Main + UX1 | OPEN — nguy cơ, cần quay cold start |

## SB-001 — Search kẹt loading sau lỗi đọc dữ liệu

**Ưu tiên:** P2. **Vị trí:** `app/src/main/java/com/vinyl/search/SearchViewModel.kt`, các hàm `observeResults`, `setQuery`, `retry`.

**Cách tái hiện cần kiểm tra:**

1. Mở Search và nhập query có kết quả.
2. Gây một lỗi đọc ở Flow `observeSearchSongs` trong môi trường test.
3. Sau khi thấy lỗi, nhập query khác thay vì bấm Retry.

**Căn cứ / kết quả sai:** `catch` nằm ngoài toàn bộ collection nên lỗi kết thúc `searchJob`. `setQuery` lại xóa lỗi và bật `isLoading`, nhưng không khởi động lại job. Query mới có thể loading mãi; nút Retry cũng mất theo thông báo lỗi.

**Hướng sửa nhỏ nhất:** bảo đảm query mới vẫn được xử lý sau lỗi. Có thể bắt lỗi trong Flow của từng query, hoặc khởi động lại observation khi job đã kết thúc. Giữ debounce và chặn kết quả cũ ghi đè query mới; tránh tạo hai collector.

**Đạt khi:** giả lập lỗi một lần → gõ query khác → có kết quả hoặc lỗi rõ, không spinner vô hạn; query rỗng vẫn xóa kết quả. Thêm test lỗi rồi phục hồi, không chỉ test happy path.

**Commit/PR sửa:** chưa có.

## SB-002 — Thao tác tua cũ có thể tác động bài vừa chuyển

**Ưu tiên:** P2. **Vị trí:** `app/src/main/java/com/vinyl/player/NowPlayingScreen.kt`, `seekPosition`, `Slider.onValueChangeFinished`; đối chiếu `PlayerController.seekTo`.

**Cách tái hiện cần kiểm tra:**

1. Phát A, bắt đầu kéo thanh tua nhưng chưa thả tay.
2. Để player chuyển sang B, hoặc bấm Next bằng tai nghe/notification trong lúc kéo. Thử A/B cùng thời lượng để loại việc Slider tự tạo lại state do đổi range.
3. Thả tay.

**Căn cứ / kết quả sai:** `seekPosition` chỉ dùng `remember`, không gắn với bài/occurrence. Khi thả tay, callback chỉ gửi số mili giây; controller tua bài hiện tại lúc đó. Vị trí định tua A có thể được áp dụng lên B, làm B nhảy sai vị trí.

**Hướng sửa nhỏ nhất:** chốt occurrence lúc bắt đầu kéo, hủy draft khi occurrence đổi và kiểm tra lại identity trước khi seek. Chỉ dùng media ID không đủ vì cùng bài có thể xuất hiện nhiều lần trong queue. Với main chưa có occurrence ID của UX1, cần chọn identity tương đương tại thời điểm triển khai.

**Đạt khi:** giữ kéo → chuyển bài → thả tay không làm tua B; kéo/thả trên cùng occurrence vẫn đúng. Thử cả hai occurrence của cùng một bài.

**Commit/PR sửa:** chưa có.

## SB-003 — Undo bỏ bài ghi đè thứ tự Shuffle vừa thay đổi

**Ưu tiên:** P2. **Phạm vi:** UX1 chưa nằm trên main tại mốc rà. **Vị trí:** `app/src/main/java/com/vinyl/player/QueueEditor.kt`, `removeItem`, `undoRemove`, `applyShuffleOrder`; `PlaybackService` khi nhận `EVENT_SHUFFLE_MODE_ENABLED_CHANGED`.

**Cách tái hiện cần kiểm tra:**

1. Tạo queue có ít nhất bốn bài, đang tắt Shuffle.
2. Bỏ một bài; sau đó bật Shuffle và ghi lại thứ tự các bài còn lại.
3. Bấm Undo bỏ bài.

**Căn cứ / kết quả sai:** record Undo giữ toàn bộ thứ tự trước khi xóa. Đổi Shuffle chỉ publish state, không vô hiệu hoặc cập nhật record này. `undoRemove` gọi `applyShuffleOrder(record.order)`, nên có thể sắp xếp lại cả những bài không bị xóa theo thứ tự cũ, ghi đè lựa chọn Shuffle mới.

**Hướng sửa nhỏ nhất:** vô hiệu Undo khi người dùng thay đổi Shuffle/thứ tự sau lần xóa; hoặc chỉ chèn lại occurrence đã bỏ vào thứ tự hiện tại. Không khôi phục nguyên permutation cũ ngoài ý nghĩa “hoàn tác bỏ một bài”.

**Đạt khi:** Remove → đổi Shuffle → Undo không đảo lại thứ tự tương đối của các bài còn lại; hoặc Undo đã được vô hiệu rõ ràng. Current và vị trí nghe không bị reset. Giữ test Undo bình thường giữa các bài trùng.

**Commit/PR sửa:** chưa có.

## SB-004 — Thông báo lỗi player còn sau khi phát đã phục hồi

**Ưu tiên:** P2. **Phạm vi:** UX1 chưa nằm trên main tại mốc rà. **Vị trí:** `app/src/main/java/com/vinyl/player/PlayerController.kt`, `reportError`, `updateState`, `next`, `playPause`.

**Cách tái hiện cần kiểm tra:**

1. Trong queue có A không còn đọc được và B vẫn hợp lệ.
2. Phát A để nhận lỗi; chuyển sang B rồi bấm Play nếu cần prepare lại.
3. Xác nhận B phát được và kiểm tra thông báo lỗi.

**Căn cứ / kết quả sai:** `reportError` lưu `operationError`; `updateState` luôn ưu tiên giá trị này hơn lỗi hiện tại của player. `next`/`playPause` không xóa nó. Vì vậy UI có thể tiếp tục báo lỗi cũ dù player đã phục hồi, tới khi có thao tác khác xóa lỗi hoặc reconnect.

**Hướng sửa nhỏ nhất:** quản lý vòng đời lỗi theo command/occurrence và xóa khi thao tác tương ứng đã phục hồi thành công. Không xóa bừa lỗi lưu dữ liệu hoặc lỗi của command khác chỉ vì một player event bất kỳ.

**Đạt khi:** A lỗi → B phát thành công → lỗi A biến mất; lỗi còn thực sự xảy ra vẫn hiện. Kiểm tra cả lỗi playback và queue command để tránh che lỗi khác.

**Commit/PR sửa:** chưa có.

## SB-005 — Nguy cơ nháy sai theme khi mở app

**Ưu tiên:** P2, nguy cơ cần kiểm chứng bằng frame lúc khởi động. **Vị trí:** `app/src/main/java/com/vinyl/settings/SettingsViewModel.kt`, mặc định `SettingsUiState.theme = SYSTEM`; `app/src/main/java/com/vinyl/MainActivity.kt`, chọn theme trước khi `isLoading` kết thúc. Đối chiếu theme cửa sổ khởi động trong `AndroidManifest.xml`.

**Cách tái hiện cần kiểm tra:**

1. Hệ thống Light, chọn Dark riêng trong Vinyl; đóng process rồi mở lại.
2. Quay các frame đầu để phân biệt splash/window của Android với nội dung Compose.
3. Thử chiều ngược lại: hệ thống Dark, Vinyl Light.

**Căn cứ / nguy cơ:** theme đã lưu được đọc bất đồng bộ, nhưng Activity dựng nội dung theo giá trị SYSTEM ban đầu mà không đợi đọc xong. Có đường render theme sai trước theme thật; thời gian IO và splash có thể khiến hiện tượng dễ hoặc khó nhìn thấy. Chưa khẳng định mọi lần mở đều nháy.

**Hướng sửa nhỏ nhất:** giữ màn khởi động/nội dung trung tính tới khi đọc theme xong, rồi dựng giao diện chính theo theme đã lưu. Phân biệt và xử lý riêng màu splash/window nếu đó là nguồn lóe sáng; vẫn có đường thoát khi đọc setting lỗi.

**Đạt khi:** cold start hai trường hợp trên không lộ frame nội dung mang theme sai; system bars đồng bộ. Lỗi đọc setting không giữ app ở màn chờ vô hạn.

**Commit/PR sửa:** chưa có.
