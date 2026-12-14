package com.example.mir2tester;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import androidx.documentfile.provider.DocumentFile;
import java.io.File;

/** Dedicated native game viewport. Uses the fixed local client resource root. */
public final class Mir2GameActivity extends Activity {
    private static final String RESOURCE_PATH = "/storage/emulated/0/mir2";
    private Mir2GameView gameView;
    private Mir2SaveStore saveStore;
    private String characterId = "";
    private String characterName = "";
    private int characterJob = 0;
    private boolean localSinglePlayer = false;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (android.os.Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            showResourceError("尚未获得所有文件访问权限。请返回启动页重新授权后再进入游戏。");
            return;
        }
        File dir = new File(RESOURCE_PATH);
        if (!dir.isDirectory()) {
            showResourceError("没有找到本地传奇客户端资源目录：\n" + RESOURCE_PATH
                + "\n\n请将十周年客户端素材放入该目录后重试。");
            return;
        }
        if (!dir.canRead()) {
            showResourceError("无法读取本地资源目录：\n" + RESOURCE_PATH
                + "\n\n请检查系统的所有文件访问权限。");
            return;
        }
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        DocumentFile root = DocumentFile.fromFile(dir);
        characterName = getIntent().getStringExtra("mir2.character.name");
        if (characterName == null || characterName.trim().isEmpty()) characterName = "无名勇士";
        characterJob = Math.max(0, Math.min(2, getIntent().getIntExtra("mir2.character.job", 0)));
        localSinglePlayer = "single".equals(getIntent().getStringExtra("mir2.mode"));
        characterId = characterName.trim().toLowerCase(java.util.Locale.ROOT) + ":" + characterJob;
        saveStore = new Mir2SaveStore(this);
        SavedCharacter restored = localSinglePlayer ? saveStore.loadCharacter(characterId) : null;
        gameView = new Mir2GameView(this, root, this::finish, characterName, characterJob, restored);
        setContentView(gameView);
    }

    @Override protected void onPause() {
        if (localSinglePlayer && saveStore != null && gameView != null && gameView.isSceneReady()) {
            saveStore.saveCharacter(new SavedCharacter(
                characterId, characterName, characterJob, gameView.savedMapId(),
                gameView.savedPlayerX(), gameView.savedPlayerY(), 1, 100, 100
            ));
        }
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (saveStore != null) saveStore.close();
        super.onDestroy();
    }

    private void showResourceError(String message) {
        new AlertDialog.Builder(this)
            .setTitle("无法进入游戏")
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton("返回启动页", (dialog, which) -> finish())
            .show();
    }
}
