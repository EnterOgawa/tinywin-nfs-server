package jp.co.enterogawa.nfs.export;

import java.nio.file.Path;
import java.util.List;

import jp.co.enterogawa.nfs.config.NfsExport;

//------------------------------------------------------------------------------
/**
 * 公開設定に従ってパスを比較します。<br><br>
 *
 * <p>クラス名称： 公開パスキー</p>
 *
 * <p>著作権： Copyright (c) 2026 EnterOgawa. All Rights Reserved.</p>
 *
 * <p>更新履歴：</p>
 * <pre>
 *     VerNo.         author        update     comment
 *     Ver.01.00.00   Shunji Ogawa  2026/12/08 新規作成
 * </pre>
 *
 * @param path	正規化した絶対パス
 * @param caseSensitive	大文字・小文字の区別
 * @author Shunji Ogawa
 * @version 01.00.00
 */
//------------------------------------------------------------------------------
public record ExportPathKey(Path path, boolean caseSensitive) {
	//--------------------------------------------------------------------------
	/**
	 * 公開設定を適用したキーを作成します。<br><br>
	 *
	 * <p>メソッド名称： 公開パスキー生成</p>
	 *
	 * @param path	対象パス
	 * @param exports	公開定義
	 * @return	パスキー
	 */
	//--------------------------------------------------------------------------
	public static ExportPathKey of( Path path, List<NfsExport> exports) {
		Path normalized = path.toAbsolutePath().normalize() ;
		// 対象パスが属する公開定義を探す
		for( NfsExport export : exports) {
			// 公開ルート内の場合
			if( normalized.startsWith( export.getPath())) {
				return new ExportPathKey( normalized, export.isCaseSensitive()) ;
			}
		}

		return new ExportPathKey( normalized, false) ;
	}

	//--------------------------------------------------------------------------
	/**
	 * 指定したパスと同じ位置、または配下か判定します。<br><br>
	 *
	 * <p>メソッド名称： パス範囲判定</p>
	 *
	 * @param root	基準パス
	 * @return	trueの場合は指定した範囲内
	 */
	//--------------------------------------------------------------------------
	public boolean startsWith( ExportPathKey root) {
		// 区別しない共有では既存のファイルシステムの比較を用いる
		if( !caseSensitive && !root.caseSensitive) {
			return path.startsWith( root.path) ;
		}

		String prefix = root.path.toString() ;
		String separator = path.getFileSystem().getSeparator() ;
		return path.toString().equals( prefix)
				|| path.toString().startsWith( prefix.endsWith( separator) ? prefix : prefix + separator) ;
	}

	/** {@inheritDoc} */
	@Override
	public boolean equals( Object other) {
		return other instanceof ExportPathKey key && caseSensitive == key.caseSensitive
				&& (caseSensitive ? path.toString().equals( key.path.toString()) : path.equals( key.path)) ;
	}

	/** {@inheritDoc} */
	@Override
	public int hashCode() {
		return caseSensitive ? path.toString().hashCode() : path.hashCode() ;
	}
}
