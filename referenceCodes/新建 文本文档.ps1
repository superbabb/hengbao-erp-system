$files = @("D:\Java\ruoyi-admin-恒宝文件版本控制(sqlserver)\ruoyi-admin-恒宝文件版本控制(sqlserver)\ruoyi-ui\src\views\fileversion\manage\index.vue", "D:\Java\ruoyi-admin-恒宝文件版本控制(sqlserver)\ruoyi-admin-恒宝文件版本控制(sqlserver)\ruoyi-ui\src\views\fileversion\log\index.vue","D:\Java\ruoyi-admin-恒宝文件版本控制(sqlserver)\ruoyi-admin-恒宝文件版本控制(sqlserver)\ruoyi-ui\src\views\fileversion\audit\index.vue")
$destRoot = "D:\Java\RuoYi-Vue-SQLServer-C (2)(1)\referenceCodes"

foreach ($file in $files) {
    $relPath = $file.Substring("C:\work\".Length)
    $destPath = Join-Path $destRoot $relPath
    $destDir = Split-Path $destPath -Parent
    New-Item -ItemType Directory -Force -Path $destDir
    Copy-Item -Path $file -Destination $destPath
}

Read-Host "按回车键退出..."