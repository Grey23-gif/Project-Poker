# PJ-Poker

Frontend quản lý quán café và giải poker, dùng React, TypeScript, Vite, Tailwind CSS và Zustand. Bản này lấy mã nguồn từ commit `4a7f2349d49eebf50fefaee50a0353170417356b` trên nhánh `feat/ui-redesign`.

## Chạy trên Windows

Cần Node.js 22.18.0 trở lên trong dòng Node 22. Từ thư mục dự án, chạy trong PowerShell:

```powershell
Set-Location .\frontend
npm.cmd ci
npm.cmd run dev
```

Mở địa chỉ Vite in ra trong terminal. Ứng dụng sử dụng dữ liệu mẫu và lưu trạng thái trên trình duyệt bằng `localStorage`. Màn hình đăng nhập cung cấp tài khoản demo. Google Fonts và một số ảnh mẫu cần kết nối Internet.

## Kiểm tra frontend

Chạy từ `frontend`:

```powershell
npm.cmd run build
npm.cmd run lint
.\node_modules\.bin\tsc.cmd -b --force
Get-ChildItem .\scripts\verify-*.mjs | Sort-Object Name | ForEach-Object {
    node $_.FullName
    if ($LASTEXITCODE -ne 0) { Write-Warning "Kiểm tra thất bại: $($_.Name)" }
}
```

`npm run build` kiểm tra TypeScript và tạo `dist/`. Chạy build trước các script kiểm tra để có CSS production cho `verify-theme-css.mjs`.

Tại commit nguồn, `verify-tournament-sessions.mjs` thất bại ở kiểm tra `data-statistics-visibility="hidden"` khi Buy-in còn mở. Chín script còn lại chạy thành công.

## Danh sách file nguồn

Lệnh sau liệt kê đúng 122 đường dẫn được lấy từ commit nguồn. `tsconfig.app.json` được điều chỉnh đường dẫn cache TypeScript sau khi sao chép.

```powershell
git -C D:\PokerSystem ls-tree -r --name-only 4a7f2349d49eebf50fefaee50a0353170417356b -- src public scripts index.html package.json package-lock.json vite.config.ts tsconfig.json tsconfig.app.json tsconfig.node.json tailwind.config.js postcss.config.js postcss.config.d.ts .oxlintrc.json design-system/cafe-poker/preserved-files.json
```

## Backend Java

Backend Spring Boot chạy độc lập với frontend. Xem [hướng dẫn chạy backend](Backend/README.md) và [kết quả Phase 1–2](docs/BACKEND-PROGRESS.md).
