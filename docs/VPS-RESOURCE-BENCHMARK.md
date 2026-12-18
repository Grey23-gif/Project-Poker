# VPS resource benchmark — chưa hoàn tất

Mục tiêu toàn stack2CPU/4GiB, dành RAM cho OS. Compose ban đầu app1.2CPU/2GiB, PostgreSQL0.6CPU/1GiB, Nginx0.2CPU/128MiB. App heap256–1024MiB, Hikari5; DB shared_buffers256MB/work_mem4MB/max_connections30. Chưa được gọi là cấu hình tối ưu dựa trên benchmark mới.

Số liệu Phase8 cũ đo app1CPU/1GiB với DB không bị giới hạn tổng; **không được tái sử dụng làm bằng chứng toàn stack VPS**. Lỗi50login44% vẫn là baseline cần kiểm tra lại. Cần chạy lại mixed POS/seat/clock/reports, đo PostgreSQL RSS, tổng cgroup CPU/memory, heap/GC/Hikari, disk/WAL và percentiles với fixture riêng. Host Windows dùng chung tải Docker cũng phải được ghi trong hạn chế phép đo.
