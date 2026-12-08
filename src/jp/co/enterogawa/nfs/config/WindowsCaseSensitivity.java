package jp.co.enterogawa.nfs.config;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

//------------------------------------------------------------------------------
/**
 * ローカルNTFSフォルダのファイル名比較属性を管理します。<br><br>
 *
 * <p>クラス名称： Windows大文字・小文字区別管理</p>
 *
 * <p>著作権： Copyright (c) 2026 EnterOgawa. All Rights Reserved.</p>
 *
 * <p>更新履歴：</p>
 * <pre>
 *     VerNo.         author        update     comment
 *     Ver.01.00.00   Shunji Ogawa  2026/12/08 新規作成
 * </pre>
 *
 * @author Shunji Ogawa
 * @version 01.00.00
 */
//------------------------------------------------------------------------------
public final class WindowsCaseSensitivity {
	/** Windowsのファイルシステムかどうか */
	private static final boolean		WINDOWS = "\\".equals( Path.of( "").getFileSystem().getSeparator()) ;

	/** ユーティリティのインスタンス生成を防ぎます。 */
	private WindowsCaseSensitivity() {
	}

	//--------------------------------------------------------------------------
	/**
	 * 指定フォルダの大文字・小文字区別を変更します。<br><br>
	 *
	 * <p>メソッド名称： 大文字・小文字区別変更</p>
	 *
	 * @param directory	対象フォルダ
	 * @param enabled	区別を有効にするか
	 * @throws IOException	属性取得または設定異常
	 */
	//--------------------------------------------------------------------------
	public static void setEnabled( Path directory, boolean enabled) throws IOException {
		// 要求された属性が設定済みの場合
		if( isEnabled( directory) == enabled) {
			return ;
		}

		requireEmptyDirectory( directory) ;
		runFsutil( "setCaseSensitiveInfo", directory, enabled ? "enable" : "disable") ;
		// 変更を確認できなかった場合は設定を反映しない
		if( isEnabled( directory) != enabled) {
			throw new IOException( "NTFS case sensitivity was not changed: " + directory) ;
		}
	}

	//--------------------------------------------------------------------------
	/**
	 * 属性を変更するフォルダが空か確認します。<br><br>
	 *
	 * <p>メソッド名称： 属性変更前の空フォルダ確認</p>
	 *
	 * @param directory	対象フォルダ
	 * @throws IOException	空でない、または内容を確認できない場合
	 */
	//--------------------------------------------------------------------------
	public static void requireEmptyDirectory( Path directory) throws IOException {
		try( var children = Files.newDirectoryStream( directory)) {
			// ファイルやサブフォルダが残っている場合
			if( children.iterator().hasNext()) {
				throw new DirectoryNotEmptyException( directory.toString()) ;
			}
		}
	}

	//--------------------------------------------------------------------------
	/**
	 * 公開フォルダと配下の通常ディレクトリの属性を確認します。<br><br>
	 *
	 * <p>メソッド名称： 公開フォルダ属性確認</p>
	 *
	 * @param root	公開フォルダ
	 * @throws IOException	属性が有効でない、または確認できない場合
	 */
	//--------------------------------------------------------------------------
	public static void validateTree( Path root) throws IOException {
		// 属性の確認が必要なのはWindowsの場合
		if( !WINDOWS) {
			return ;
		}

		Files.walkFileTree( root, new SimpleFileVisitor<Path>() {
			@Override
			public FileVisitResult preVisitDirectory( Path directory, BasicFileAttributes attributes) throws IOException {
				// 配下に区別しないフォルダがある場合は公開を中止する
				if( !isEnabled( directory)) {
					throw new IOException( "NTFS case sensitivity is disabled: " + directory) ;
				}

				return FileVisitResult.CONTINUE ;
			}
		}) ;
	}

	//--------------------------------------------------------------------------
	/**
	 * 新規作成したフォルダが公開設定の属性を持つことを確認します。<br><br>
	 *
	 * <p>メソッド名称： 新規フォルダ属性反映</p>
	 *
	 * @param directory	作成先
	 * @param export	公開定義
	 * @throws IOException	作成または属性設定異常
	 */
	//--------------------------------------------------------------------------
	public static void createDirectory( Path directory, NfsExport export) throws IOException {
		Files.createDirectory( directory) ;
		// 区別するWindows共有の場合は継承結果を確認する
		if(( WINDOWS && export != null && export.isCaseSensitive())) {
			try {
				setEnabled( directory, true) ;
			} catch( IOException ex) {
				try {
					Files.delete( directory) ;
				} catch( IOException cleanup) {
					ex.addSuppressed( cleanup) ;
				}

				throw ex ;
			}
		}
	}

	//--------------------------------------------------------------------------
	/**
	 * フォルダの区別属性を確認します。<br><br>
	 *
	 * <p>メソッド名称： 区別属性取得</p>
	 *
	 * @param directory	対象フォルダ
	 * @return	trueの場合は区別する
	 * @throws IOException	属性を確認できない場合
	 */
	//--------------------------------------------------------------------------
	public static boolean isEnabled( Path directory) throws IOException {
		directory = directory.toAbsolutePath().normalize() ;
		// ボリュームルート、リンク、NTFS以外を対象から外す
		if(( !WINDOWS || directory.getParent() == null
				|| directory.getRoot().toString().startsWith( "\\\\")
				|| !Files.isDirectory( directory, LinkOption.NOFOLLOW_LINKS)
				|| !directory.toRealPath().toString().equals( directory.toRealPath( LinkOption.NOFOLLOW_LINKS).toString())
				|| !"NTFS".equalsIgnoreCase( Files.getFileStore( directory).type()))) {
			throw new IOException( "A local NTFS directory is required: " + directory) ;
		}

		String result = runFsutil( "queryCaseSensitiveInfo", directory) ;
		String state = result.replace( directory.toString(), "") ;
		// fsutilの日本語・英語の状態表示から属性を判定する
		if(( state.endsWith( " is enabled.") || state.contains( " の大文字と小文字を区別する属性が有効にな"))) {
			return true ;
		}

		// 属性が無効と確認できた場合
		if(( state.endsWith( " is disabled.") || state.contains( " の大文字と小文字を区別する属性が無効にな"))) {
			return false ;
		}

		throw new IOException( "Cannot determine NTFS case sensitivity: " + result) ;
	}

	//--------------------------------------------------------------------------
	/**
	 * Windowsのフォルダ属性コマンドを実行します。<br><br>
	 *
	 * <p>メソッド名称： フォルダ属性コマンド実行</p>
	 *
	 * @param operation	fsutilサブコマンド
	 * @param directory	対象フォルダ
	 * @param options	追加引数
	 * @return	コマンド出力
	 * @throws IOException	実行異常
	 */
	//--------------------------------------------------------------------------
	private static String runFsutil( String operation, Path directory, String... options) throws IOException {
		String systemRoot = System.getenv( "SystemRoot") ;
		// Windowsシステムフォルダが取得できない場合
		if(( systemRoot == null || systemRoot.isBlank())) {
			throw new IOException( "SystemRoot is unavailable.") ;
		}

		var command = new ArrayList<>( List.of(
				Path.of( systemRoot, "System32", "fsutil.exe").toString(),
				"file", operation, directory.toString())) ;
		command.addAll( List.of( options)) ;
		Process process = new ProcessBuilder( command).redirectErrorStream( true).start() ;
		try {
			// 属性コマンドの終了を待つ
			if( !process.waitFor( 10, TimeUnit.SECONDS)) {
				throw new IOException( "fsutil timed out: " + directory) ;
			}

			String result = new String( process.getInputStream().readAllBytes(),
					Charset.forName( System.getProperty( "native.encoding", "UTF-8"))).strip() ;
			// 属性コマンドが失敗した場合
			if( process.exitValue() != 0) {
				throw new IOException( "fsutil " + operation + ": " + directory + ": " + result) ;
			}

			return result ;
		} catch( InterruptedException ex) {
			Thread.currentThread().interrupt() ;
			throw new IOException( "fsutil interrupted: " + directory, ex) ;
		} finally {
			process.destroyForcibly() ;
			process.getInputStream().close() ;
		}
	}
}
