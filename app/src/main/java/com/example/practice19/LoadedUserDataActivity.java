package com.example.practice19;

import android.content.Intent;
import android.media.MediaPlayer;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

public class LoadedUserDataActivity extends AppCompatActivity {

    private MediaPlayer mPlayer;
    private final Runnable openMain = () -> {
        Class<?> next = UserStaticInfo.profileId == null ? SignActivity.class : MainActivity.class;
        startActivity(new Intent(this, next));
        finish();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_loaded_user_data);
    }

    @Override
    protected void onStart() {
        super.onStart();

        mPlayer = MediaPlayer.create(this, R.raw.noise);

        if (mPlayer != null) {
            mPlayer.setVolume(0.2f, 0.2f);
            mPlayer.setLooping(true);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().postDelayed(openMain,
                getResources().getInteger(R.integer.twotwo_loaded_time));

        if (mPlayer != null) {
            mPlayer.start();
        }
    }

    @Override
    protected void onPause() {
        getWindow().getDecorView().removeCallbacks(openMain);
        if (mPlayer != null && mPlayer.isPlaying()) {
            mPlayer.pause();
        }

        super.onPause();
    }

    @Override
    protected void onStop() {
        if (mPlayer != null) {
            mPlayer.stop();
            mPlayer.release();
            mPlayer = null;
        }

        super.onStop();
    }
}
