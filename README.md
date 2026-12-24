# 私密相簿

把指定的相片存進 App 自己的儲存空間。相片仍在手機裡，但檔案管理器、三星相簿、Google 相簿都看不到，只有打開這個 App 才能看。

**下載：<https://github.com/even99322/album_app/releases/latest/download/album_app.apk>**（Android 13 以上）

## 安裝（Galaxy S26 Ultra）

1. 用手機瀏覽器打開上面的連結下載 APK。
2. 如果被擋下，到「設定 › 安全性與隱私權 › 自動封鎖程式」暫時關閉，再安裝一次。
3. 系統詢問時，允許瀏覽器「安裝不明應用程式」。

## 使用

- **加入相片**：選好相片後按「移入」。App 會先完整複製並核對檔案，再由系統詢問是否刪除原始檔；按「允許」後，手機相簿裡就不會再有這張。
- **匯出**：長按選取相片，可以匯出回 `Pictures/私密相簿匯出`。
- **更新**：每次打開 App 會自動檢查 GitHub 上的新版本；Wi-Fi 下自動下載，按「安裝」即可。也可以從右上角 ⓘ 手動檢查。

## 注意

- **解除安裝或清除 App 資料會刪掉裡面的相片。** 換手機或移除 App 前請先匯出。
- 已經備份到 Google 相簿、OneDrive 等雲端的相片，要到雲端另外刪除。

## 原理

相片放在 App 的內部儲存空間 `/data/data/com.even99322.album/files`。Android 只允許 App 讀取自己的內部儲存空間，也不會把這裡的檔案編入媒體庫。

## 發布新版本

```powershell
.\release.ps1 -Version 1.0.1 -Notes "更新內容"
```

腳本會編譯、簽章、推送標籤，再由 GitHub Actions 建立 Release。

`keystore/` 是簽章金鑰，不會上傳（repo 是公開的）。**請自行備份**：遺失後就無法再更新已安裝的 App，只能解除安裝重來。
