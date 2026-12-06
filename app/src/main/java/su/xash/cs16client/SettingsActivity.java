package su.xash.cs16client;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

import su.xash.engine.SteamIdConnect;
import su.xash.engine.SteamOpenId;

/**
 * Settings tab (build 113: "add settings that in xash crash log and
 * more"): engine launch options (-log / -dev, persisted and read by
 * MainActivity.launchEngine), the engine crash-log viewer entry and
 * the about block.
 */
public class SettingsActivity extends Activity {
	private TextView logStatus;

	@Override
	protected void onCreate( Bundle savedInstanceState ) {
		super.onCreate( savedInstanceState );
		setContentView( R.layout.activity_settings );

		// shared bottom tab bar: Settings tab is inert here
		TabBar.init( this, TabBar.TAB_SETTINGS );

		final SharedPreferences prefs = getPreferences( MODE_PRIVATE );

		final PillSwitch logSwitch = (PillSwitch) findViewById( R.id.settings_opt_log );
		final PillSwitch devSwitch = (PillSwitch) findViewById( R.id.settings_opt_dev );
		logSwitch.setChecked( prefs.getBoolean( "engine_log", true ));
		devSwitch.setChecked( prefs.getBoolean( "engine_dev", true ));

		PillSwitch.OnCheckedChangeListener listener = new PillSwitch.OnCheckedChangeListener() {
			@Override
			public void onCheckedChanged( PillSwitch buttonView, boolean isChecked ) {
				prefs.edit()
					.putBoolean( "engine_log", logSwitch.isChecked())
					.putBoolean( "engine_dev", devSwitch.isChecked())
					.apply();
			}
		};
		logSwitch.setOnCheckedChangeListener( listener );
		devSwitch.setOnCheckedChangeListener( listener );

		logStatus = (TextView) findViewById( R.id.settings_log_status );

		findViewById( R.id.settings_log_open ).setOnClickListener(
			new View.OnClickListener() {
				@Override
				public void onClick( View v ) {
					startActivity( new Intent( SettingsActivity.this, LogViewerActivity.class ));
				}
			});

		findViewById( R.id.settings_log_share ).setOnClickListener(
			new View.OnClickListener() {
				@Override
				public void onClick( View v ) {
					if( !EngineLog.share( SettingsActivity.this ))
						Toast.makeText( SettingsActivity.this,
							R.string.logviewer_nothing, Toast.LENGTH_SHORT ).show();
				}
			});

		findViewById( R.id.settings_log_clear ).setOnClickListener(
			new View.OnClickListener() {
				@Override
				public void onClick( View v ) {
					if( EngineLog.clear( SettingsActivity.this ))
						Toast.makeText( SettingsActivity.this,
							R.string.settings_log_cleared, Toast.LENGTH_SHORT ).show();
					refreshLogStatus();
				}
			});

		bindSteamViews();
		refreshLogStatus();
		refreshAbout();
		refreshSteam();
	}

	@Override
	protected void onResume() {
		super.onResume();
		// build 74: coming back from Chrome must show the new state right
		// away (signed in / signed out)
		refreshSteam();
	}

	// ------------------------------------------------------------------
	// build 74: Steam account card - OpenID proof only. The card shows the
	// Steam ID written by the OpenID flow into
	// <basedir>/<gamedir>/friends/steamid.txt. The single action opens
	// Chrome to prove account ownership; there is no manual ID entry and
	// no in-app browser. If the user does not finish, the flow fails.
	// ------------------------------------------------------------------
	private TextView mSteamIdLine;
	private View steamSignIn;
	private View steamSignOut;

	private void refreshSteam() {
		mSteamIdLine = (TextView) findViewById( R.id.settings_steam_id );
		TextView title = (TextView) findViewById( R.id.settings_steam_title );
		steamSignIn = findViewById( R.id.settings_steam_openid );
		steamSignOut = findViewById( R.id.settings_steam_signout );

		String id = readSteamId();
		boolean signedIn = id.length() > 0;

		if( signedIn ) {
			title.setText( R.string.settings_steam_signed );
			mSteamIdLine.setText( "Steam ID: " + id );
		} else {
			title.setText( R.string.settings_steam_not_signed );
			mSteamIdLine.setText( R.string.settings_steam_hint );
		}

		// build 75: one action at a time - sign in when signed out,
		// log out when signed in
		if( steamSignIn != null )
			steamSignIn.setVisibility( signedIn ? View.GONE : View.VISIBLE );
		if( steamSignOut != null )
			steamSignOut.setVisibility( signedIn ? View.VISIBLE : View.GONE );

		android.util.Log.i( "Settings",
			"[A7] build75: settings steam card " + ( signedIn ? ("id " + id) : "not signed in" ));
	}

	void bindSteamViews() {
		// build 75: OpenID proof is the only Steam sign-in. Chrome opens,
		// the account owner completes the login, the local listener
		// verifies it. Log out restores the pre-sign-in player name.
		steamStatus = (TextView) findViewById( R.id.settings_steam_status );
		steamSignIn = findViewById( R.id.settings_steam_openid );
		steamSignOut = findViewById( R.id.settings_steam_signout );

		steamSignIn.setOnClickListener(
			new View.OnClickListener() {
				@Override
				public void onClick( View v ) {
					signInWithSteam();
				}
			});

		steamSignOut.setOnClickListener(
			new View.OnClickListener() {
				@Override
				public void onClick( View v ) {
					signOutOfSteam();
				}
			});
	}

	// build 75: remove the Steam identity and put the original name back.
	// The in-game menu applies it on its next frame.
	private void signOutOfSteam() {
		SteamIdConnect.signOut( gameRoot());
		refreshSteam();
		showSteamStatus( "Signed out - your original player name is back." );
	}

	private TextView steamStatus;

	// <basedir>/<gamedir> for the game currently picked in the launcher
	private File gameRoot() {
		String gamedir = currentGameDir();
		File root;
		try {
			root = android.os.Environment.getExternalStorageDirectory();
			if( root == null )
				throw new IllegalStateException();
		} catch( Throwable t ) {
			root = new File( "/storage/emulated/0" );
		}
		return new File( new File( root, "xash" ), gamedir );
	}

	// 0 = cstrike, 1 = valve, 2 = czero (stored by MainActivity.launchEngine)
	private String currentGameDir() {
		int game = getSharedPreferences( "MainActivity", MODE_PRIVATE )
			.getInt( "selected_game", 0 );
		return game == 1 ? "valve" : ( game == 2 ? "czero" : "cstrike" );
	}

	private void showSteamStatus( String text ) {
		if( steamStatus == null )
			return;
		steamStatus.setText( text != null ? text : "" );
		steamStatus.setVisibility( text != null && !text.isEmpty() ? View.VISIBLE : View.GONE );
	}

	// build 74: OpenID proof sign-in - Chrome proves the account ownership,
	// the local listener verifies it keylessly and the verified id lands in
	// the account files. No manual ID and no in-app browser; if the proof is
	// not completed the flow fails and reports it.
	private void signInWithSteam() {
		showSteamStatus( "Opening Chrome for the Steam sign-in ..." );

		SteamOpenId.start( this, gameRoot(), new SteamIdConnect.Listener() {
			@Override
			public void onStatus( String status ) {
				showSteamStatus( status );
			}

			@Override
			public void onConnected( String steamId64, String persona, boolean changed ) {
				refreshSteam(); // card title + ID line pick the new id up
			}

			@Override
			public void onDone( boolean ok ) {
				if( ok )
					showSteamStatus( "Steam account connected." );
			}
		});
	}

	// friends/steamid.txt under the currently selected game dir, trimmed
	private String readSteamId() {
		try {
			int game = getSharedPreferences( "MainActivity", MODE_PRIVATE )
				.getInt( "selected_game", 0 );
			String gamedir = game == 1 ? "valve" : ( game == 2 ? "czero" : "cstrike" );

			File xash;
			try {
				xash = new File( android.os.Environment.getExternalStorageDirectory(), "xash" );
			} catch( Throwable t ) {
				xash = new File( "/storage/emulated/0/xash" );
			}

			File f = new File( new File( xash, gamedir ), "friends/steamid.txt" );
			if( !f.isFile())
				return "";

			// plain stream read: works on every API level this app supports
			java.io.FileInputStream in = new java.io.FileInputStream( f );
			try {
				java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
				byte[] chunk = new byte[256];
				int n;
				while(( n = in.read( chunk )) > 0 )
					out.write( chunk, 0, n );
				return new String( out.toByteArray(), "UTF-8" ).trim();
			} finally {
				in.close();
			}
		} catch( Throwable t ) {
			return "";
		}
	}

	private void refreshLogStatus() {
		File f = EngineLog.find( this );
		if( f == null )
			logStatus.setText( R.string.settings_log_missing );
		else
			logStatus.setText( EngineLog.describe( f ));
	}

	private void refreshAbout() {
		TextView version = (TextView) findViewById( R.id.settings_version );
		TextView engine = (TextView) findViewById( R.id.settings_engine_status );

		try {
			PackageInfo pi = getPackageManager().getPackageInfo( getPackageName(), 0 );
			version.setText( "FreshStrike  v" + pi.versionName );
		} catch( Throwable t ) {
			version.setText( "FreshStrike" );
		}

		// build 114 merge: the engine is compiled into this APK - there is no
		// separate engine package to report anymore
		engine.setText( R.string.settings_engine_missing );
	}
}
