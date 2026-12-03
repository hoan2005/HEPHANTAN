# Bus Station Management

Backend quản lý chuyến xe với đăng ký/đăng nhập, phân quyền theo vai trò, quản lý tuyến đường, xe, tài xế và CRUD chuyến xe.

## Công nghệ

- Java 21, Spring Boot 3.2.5
- Spring Data JPA / Hibernate
- MySQL 8+
- Flyway
- Springdoc OpenAPI (Swagger UI)
- Lombok

## Mã định danh dễ đọc (tự động sinh)

Để khách hàng dễ kiểm soát, hệ thống sinh mã business thay vì hiển thị UUID:

| Đối tượng | Mã | Trường |
|-----------|-----|--------|
| Khách hàng | `KH-0001` | `customerCode` |
| Tài xế | `DRV-0001` | `customerCode` |
| Tuyến đường | `RTE-0001` | `code` |
| Xe | `VEH-0001` | `vehicleCode` |
| Chuyến xe | `TRIP-0001` | `tripCode` |
| Vé | `TKT-0001` | `ticketCode` |

## Chạy trên Windows bằng PowerShell

### 1. Chuẩn bị Java, Maven và Docker Desktop

Nếu chưa có JDK 21, chạy `winget install --id EclipseAdoptium.Temurin.21.JDK --exact`.
Mở lại PowerShell và kiểm tra bằng `java -version` và `javac -version`. Cần Maven để build lại backend và Node.js/npm để chạy giao diện. Mở Docker Desktop trước khi chạy MySQL.

### 2. Khởi động MySQL 8.4

```powershell
Set-Location D:\JAVA\QLNX
if (-not (Test-Path -LiteralPath '.env')) {
    @(
        "MYSQL_PASSWORD=$([guid]::NewGuid().ToString('N'))"
        "MYSQL_ROOT_PASSWORD=$([guid]::NewGuid().ToString('N'))"
    ) | Set-Content -LiteralPath '.env' -Encoding Ascii
}
docker compose up -d --wait
```

MySQL nghe tại `127.0.0.1:3307` và lưu dữ liệu trong volume `qlnx_mysql-data`.
Giữ file `.env` để tiếp tục dùng mật khẩu đã cấp khi khởi tạo volume. `docker compose stop` dừng MySQL và giữ dữ liệu.

### 3. Chạy backend Spring Boot

Trong PowerShell tại thư mục dự án, chạy các lệnh sau để kết nối tới MySQL trong Docker.
Flyway tạo bảng và nạp dữ liệu mẫu khi backend khởi động với cơ sở dữ liệu mới.
Nếu chưa có file JAR hoặc vừa sửa mã nguồn, chạy `mvn package` trước lệnh `java -jar`.

```powershell
Set-Location D:\JAVA\QLNX
if (-not (Get-Command java.exe -ErrorAction SilentlyContinue)) {
    $env:Path += ';' + [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
}
$dbConfig = Get-Content -LiteralPath '.env' -Raw | ConvertFrom-StringData
$env:SPRING_DATASOURCE_URL = 'jdbc:mysql://127.0.0.1:3307/qlnhaxe_java?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC'
$env:SPRING_DATASOURCE_USERNAME = 'qlnx_app'
$env:SPRING_DATASOURCE_PASSWORD = $dbConfig.MYSQL_PASSWORD
java -jar .\target\bus-station-management-1.0.0.jar --server.port=8081
```

Trên máy này có thể dùng Maven trong thư mục môi trường Java và kho thư viện đã tải sẵn.

```powershell
& '..\build\windows-tools\apache-maven-3.9.11\bin\mvn.cmd' -o "-Dmaven.repo.local=$PWD\..\build\windows-tools\maven-repository" package
```

## Truy cập ứng dụng

- API gốc: `http://localhost:8081`
- Swagger UI: `http://localhost:8081/swagger-ui.html`
- API docs JSON: `http://localhost:8081/v3/api-docs`

## Tài khoản ban đầu

- Email: `admin@busstation.com`
- Mật khẩu: `admin123`
- Vai trò: `ADMIN`

Đăng ký công khai tạo tài khoản `CUSTOMER`; chỉ tài khoản `ADMIN` mới có thể tạo tài xế và thực hiện ghi/xóa dữ liệu tuyến, xe, chuyến.

## API chính

| API | Quyền |
|-----|-------|
| `POST /api/auth/register` | Public |
| `POST /api/auth/login` | Public |
| `POST /api/auth/logout` | Đã đăng nhập |
| `GET /api/auth/me` | Đã đăng nhập |
| `GET /api/routes` | Public |
| `GET /api/routes/{id}` | Public |
| `GET /api/routes/code/{code}` | Public |
| `POST/PUT/DELETE /api/routes/**` | ADMIN |
| `GET /api/vehicles` | Public |
| `GET /api/vehicles/{id}` | Public |
| `GET /api/vehicles/code/{vehicleCode}` | Public |
| `POST/PUT/DELETE /api/vehicles/**` | ADMIN |
| `GET /api/trips` | Public |
| `GET /api/trips/{id}` | Public |
| `GET /api/trips/code/{tripCode}` | Public |
| `GET /api/trips/search` | Public |
| `POST/PUT/DELETE /api/trips/**` | ADMIN |
| `GET /api/drivers/**` | ADMIN |
| `POST /api/tickets` | Đã đăng nhập |
| `POST /api/tickets/{id}/pay` | Chủ vé gửi ảnh chuyển khoản qua trường `receipt` trong form multipart |
| `GET /api/tickets/{id}/payment-receipt` | ADMIN xem ảnh chuyển khoản |
| `POST /api/tickets/{id}/approve-payment` | ADMIN xác nhận nhận tiền và hoàn tất đặt vé |
| `GET /api/tickets/me` | Đã đăng nhập |
| `GET /api/tickets/search` | Đã đăng nhập |

Các API yêu cầu session đăng nhập, ngoại trừ đăng ký và đăng nhập. Các thao tác tạo/sửa/xóa tuyến, xe, chuyến và quản lý tài xế chỉ dành cho ADMIN.

## Giao diện React

Giao diện tiếng Việt nằm trong thư mục `frontend`. Sau khi chạy MySQL và Spring Boot,
mở một cửa sổ PowerShell khác và chạy các lệnh sau.

```powershell
Set-Location D:\JAVA\QLNX\frontend
npm.cmd ci
npm.cmd run dev -- --port 5174
```

Mở [giao diện tại cổng 5174](http://localhost:5174). Vite chuyển tiếp
`/api` sang Spring Boot tại cổng `8081` và giữ cookie đăng nhập theo cùng nguồn. Nếu backend
dùng cổng khác, đặt `$env:BUS_API_TARGET` thành địa chỉ backend trước khi chạy Vite.

### Thanh toán vé

Sau khi chọn ghế, khách có 5 phút để mở mục **Vé của tôi**, nhấn **Thanh toán** và gửi ảnh chuyển khoản PNG hoặc JPEG tối đa 5 MB. Vé hết hạn sẽ bị hủy và ghế được mở bán lại. Vé đã gửi ảnh đúng hạn tiếp tục giữ ghế trong lúc chờ duyệt. Trong **Quản lý vé**, admin mở **Xem ảnh và duyệt**, đối chiếu giao dịch ngân hàng rồi nhấn **Xác nhận đã nhận tiền** để hoàn tất đặt vé.

Giao diện mặc định hiển thị QR thử nghiệm. Để dùng mã QR nhận tiền thật của nhà xe, đặt `VITE_BANK_QR_URL` trỏ tới ảnh QR của nhà xe trước khi chạy hoặc build Vite. Khách nhập số tiền và mã vé theo thông tin hiển thị nếu mã QR ngân hàng chưa điền sẵn.

- Khách có thể tìm chuyến, đăng nhập hoặc tạo tài khoản, chọn ghế và xem vé.
- Quản trị viên có màn hình tổng quan, quản lý chuyến, tuyến, xe, tài xế và
  tra cứu vé. Nhân viên có thể tra cứu vé.
- Trong ô chọn, bấm để mở toàn bộ danh sách hoặc gõ tên, mã, biển số hay
  số điện thoại tùy trường. Có thể gõ tiếng Việt không dấu và dùng phím
  lên, xuống, Enter để chọn.
- Sơ đồ ghế lấy danh sách số ghế đã đặt từ
  `GET /api/trips/{id}/occupied-seats`. Spring Boot kiểm tra lại tình trạng
  ghế khi khách gửi yêu cầu đặt.

Chạy `npm run build` trong `frontend` để tạo `frontend/dist`. Khi triển khai
bản build, phục vụ thư mục này và chuyển tiếp đường dẫn `/api` đến Spring Boot
trên cùng tên miền.
