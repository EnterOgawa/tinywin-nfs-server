# QNX 4.25 mount メモ

## サーバー

既定のサーバー側 mount 名は `/export` です。
追加のサーバー側 mount 名は、管理ツールの共有タブから登録できます。

管理ツールに表示する QNX 側の既定 mount point は `/mnt` です。

`/export` として公開する Windows フォルダは、管理ツールの共有フォルダ設定で指定します。
変更後は設定を保存し、Windows サービスを再起動してください。

既定の UDP/TCP ポート:

- portmap: `111`
- nfsd: `2049`
- mountd: `20048`

Windows ファイアウォールで、これらの UDP/TCP ポートを許可する必要があります。

## QNX 4.25

mount 前に、QNX の NFS filesystem manager が起動していることを確認します。

```sh
ps -ef
```

`NFSfsys` が表示されない場合は起動します。

```sh
NFSfsys &
```

mount コマンド例:

```sh
mount_nfs windows-host:/export /mnt
```

別の export 名を設定している場合は、その名前を mount します。

```sh
mount_nfs windows-host:/work /mnt/work
```

Windows サーバーが MOUNT 要求を受け付けているにもかかわらず mount コマンドが `No such process` を返す場合、QNX 側で `NFSfsys` が起動していない可能性が高いです。

管理ツールでは、これらの値を編集し、生成された `mount_nfs` コマンドをコピーできます。

クライアント側で mount option を指定できる場合は、NFSv2 と UDP を優先します。

## 実機回帰確認

v1.8.0 以降のリリース前には、QNX 4.25 実機または同等の検証環境で以下を確認します。

| 観点 | QNX 側操作 | Windows サーバー側確認 |
|---|---|---|
| mount | `mount_nfs windows-host:/export /mnt` | `nfs-server.log` に MOUNT/NFS 要求が出る |
| ファイル作成 | `/mnt` 配下へ小さいテキストを作成 | export フォルダに同じ内容で作成される |
| ファイル更新 | QNX 側で追記または上書き | Windows 側から内容を読める |
| rename | QNX 側でファイル名変更 | 変更前が消え、変更後が存在する |
| delete | QNX 側でファイル削除 | Windows 側から消えている |
| ディレクトリ | QNX 側で mkdir/rmdir | Windows 側でも作成/削除される |
| ディレクトリコピー | 複数ファイルを含むフォルダを `/mnt` へコピー | 件数とサイズが一致する |
| 大量削除 | コピーしたフォルダを QNX 側から削除 | `.nfs*` 形式の残骸が残らない |
| symlink | symlink を含むコピーを実施 | 作成可否が Windows symlink 権限どおりで、代替通常ファイルを作らない |

Windows 側では、可能な範囲で件数と合計サイズを確認します。

```powershell
Get-ChildItem C:\ProgramData\EnterOgawa\TinyWinNFS Server\export -Recurse -File |
    Measure-Object -Property Length -Sum
```

比較元のディレクトリを Windows 側にも用意できる場合は、チェックサムで確認します。

```powershell
Get-ChildItem .\source -Recurse -File | Sort-Object FullName | Get-FileHash -Algorithm SHA256
Get-ChildItem .\export -Recurse -File | Sort-Object FullName | Get-FileHash -Algorithm SHA256
```

QNX 側で操作が失敗した場合は、以下を記録します。

- QNX 側のコマンドとエラーメッセージ。
- `ps -ef` の `NFSfsys` 状態。
- Windows 側 `C:\ProgramData\EnterOgawa\TinyWinNFS Server\logs\nfs-server.log` の該当時刻。
- WinSW ログ `C:\Program Files\EnterOgawa\TinyWinNFS Server\service\winsw` の該当時刻。
- 操作対象の export 名、Windows フォルダ、QNX mount point。

issue コメントへ転記する場合は、以下の形式を使います。

```text
QNX 4.25 実機確認:
- mount:
- create/update/read:
- rename/delete:
- directory copy:
- large copy/delete:
- symlink:
- Windows側件数/サイズ:
- 残課題:
```

## v1.13.0 互換確認ケース

v1.13.0 では、QNX 4.25 実機で必要な確認と、ローカル単体テストで代替できる確認を分けて扱います。

| 確認 | ローカル自動確認 | QNX 4.25 実機確認 |
|---|---|---|
| NFSv2 基本手続き | `AllTests` の NFSv2 procedure | `mount_nfs` 後の作成、読込、更新 |
| NFSv2 エラー応答 | `NOENT`、`EXIST`、`NOTDIR` の単体テスト | 実操作で異常終了しないこと |
| 属性応答 | type、mode、uid、gid、size の単体テスト | Phindows などから表示が破綻しないこと |
| 双方向編集 | Windows 側直接編集と NFS 経由編集の単体テスト | QNX 側編集が Windows 側に反映されること |
| 大量コピー | ローカルRPCベンチマークと長時間負荷ループ | 実フォルダコピーの件数、サイズ、内容確認 |
| 大量削除 | `.nfsX*` 互換削除の単体テスト | QNX 側削除後に残骸が残らないこと |
| 階層コピー | サービススモークテストの任意整合性確認 | 深い階層と複数ファイルのコピー |
| symlink / link | `READLINK`、`SYMLINK`、`LINK` の単体テスト | Windows 権限どおりに作成成功または明示失敗すること |

## 制約の切り分け

QNX 側制約:

- `NFSfsys` が起動していない場合、Windows 側が正常でも `mount_nfs` は失敗します。
- QNX 4.25 は古いクライアントのため、NFSv2/UDP 経路を主確認対象にします。
- symlink、特殊ファイル、古いファイル名エンコードは、QNX 側のコピー元の状態に依存します。
- `.nfsX*` 形式の一時名は、削除中のファイルやディレクトリを扱う QNX 側互換挙動として観測されます。

Windows 側制約:

- Windows symlink 作成は、サービスアカウント権限、開発者モード、ファイルシステムに依存します。
- device node など Windows に存在しない特殊ファイルは通常ファイルへ代替しません。
- 大文字・小文字だけが異なる名前を共存させる場合は、[NTFS 共有の設定手順](windows_filesystem_constraints.md#大文字小文字)に従います。

### tgz 展開時のパーミッション

TinyWinNFS Server は、展開ツールから `CREATE`、`MKDIR`、`SETATTR` で受け取ったモードを NFS 属性に保持します。作成時の `0444` なども、後続のファイルデータ書き込みを妨げずに保持します。

NFSv2 では、一部の旧クライアントが送る `0x0000ffff` をモード未指定として扱います。新規ファイルには既定のモードが使われ、時刻だけを更新する `SETATTR` は既存のモードを変更しません。旧版で誤って記録されたモードは元の値を判別できないため自動修正しません。元のアーカイブがある場合は、別の空フォルダへ再展開して確認してください。

展開後に差が出る場合は、アーカイブ内のモードと、QNX のローカルディスクに同じ手順で展開した結果を比較してください。展開ツールが `umask` 等を適用した値を NFS へ送る場合、サーバーにはアーカイブ内の元の値が送られません。権限を保持するオプションは使用中の展開ツールで確認してください。QNX 4.25 付属の `pax` の `-p` はアクセス時刻の保持です。[QNX 4.25 pax リファレンス](https://www.qnx.com/developers/docs/qnx_4.25_docs/qnx4/utils/p/pax.html)
- ウイルス対策ソフトや Explorer の表示更新タイミングにより、コピー直後の見え方が遅れる場合があります。

## 現在の範囲

QNX 4.25 検証では、UDP 上の NFSv2 読み書き操作と複数 export 設定を確認します。

実装済み NFSv2 procedure:

- `NULL`
- `ROOT`
- `GETATTR`
- `LOOKUP`
- `READLINK`
- `READ`
- `WRITECACHE`
- `WRITE`
- `CREATE`
- `REMOVE`
- `RENAME`
- `LINK`
- `SYMLINK`
- `MKDIR`
- `RMDIR`
- `READDIR`
- `STATFS`

NFS lock manager は、意図的に現在の範囲外としています。
ファイル名エンコードの既定値は UTF-8 です。古いクライアントで別の Java Charset が必要な場合は、`filename.charset` で変更できます。

新しいクライアント向けに TCP 通信方式も実装済みです。NFS lock manager は引き続き範囲外であり、QNX 4.25 は NFSv2/UDP 経路で検証します。

## リンク互換性

TinyWinNFS は、実際の Windows ファイルシステム上のリンクを NFS 経由で公開します。

- `READLINK` は、壊れた symlink を含め、実際の symlink に保存されたリンク先を返します。
- `SYMLINK` は、サービスアカウントとファイルシステムが許可する場合のみ Windows symlink を作成します。
- Windows が symlink 作成を拒否した場合、TinyWinNFS は NFS 失敗ステータスを返し、代替の通常ファイルは作成しません。
- `LINK` は、Windows が対象に対して対応している場合に hard link を作成します。

そのため、symlink を含む QNX ディレクトリコピーでは、Windows export 上に実際の symlink が作成されるか、その項目だけが失敗します。サーバー側ファイルツリーを壊すような代替通常ファイルは作成しません。device node などの特殊ファイルも通常ファイルとして代替しません。
