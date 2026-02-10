package com.example.naser;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Bundle;

import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Random;


public class menuFragment extends Fragment {

    View view;
    Button myButton1;
    TextView myText1;
    Button btnRecord1;
    Button btnStopRecord;
    Button btnPlay;
    Button btnDelete;

    private MediaRecorder recorder;
    private MediaPlayer mediaPlayer;
    private String filePath;
    private boolean isRecording = false;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {

        view = inflater.inflate(R.layout.fragment_menu, container, false);

        if (ContextCompat.checkSelfPermission(getActivity(),
                Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    1
            );
        }


        myButton1 = view.findViewById(R.id.myButton1);
        myText1 = view.findViewById(R.id.myText1);
        btnRecord1 = view.findViewById(R.id.btnRecord1);
        btnStopRecord = view.findViewById(R.id.btnStopRecord);
        btnPlay = view.findViewById(R.id.btnPlay);
        btnDelete = view.findViewById(R.id.btnDelete);

        filePath = getActivity().getExternalFilesDir(null).getAbsolutePath() + "/recorded_audio.3gp";
        updatePlayDeleteState();

        ArrayList<String> arrWord = new ArrayList<>();

        arrWord.add("جمل");
        arrWord.add("باب");
        arrWord.add("حصان");
        arrWord.add("سيارة");
        arrWord.add("خروف");
        arrWord.add("كرسي");
        arrWord.add("قطة");
        arrWord.add("دفتر");
        arrWord.add("نمر");
        arrWord.add("اسد");

/*
        myButton1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {

                Random r = new Random();

                int x = r.nextInt(arrWord.size());

                myText1.setText(arrWord.get(x));

            }
        });
*/

        btnRecord1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startRecording();
                btnRecord1.setVisibility(View.GONE);
                btnStopRecord.setVisibility(View.VISIBLE);
            }
        });

        btnStopRecord.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopRecording();
                btnStopRecord.setVisibility(View.GONE);
                btnRecord1.setVisibility(View.VISIBLE);
                updatePlayDeleteState();
                Toast.makeText(getContext(), "تم إنهاء التسجيل", Toast.LENGTH_SHORT).show();
            }
        });

        btnPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playRecording();
            }
        });

        btnDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                deleteRecording();
            }
        });

        return view;
    }

    private void updatePlayDeleteState() {
        boolean hasRecording = filePath != null && new File(filePath).exists();
        btnPlay.setEnabled(hasRecording);
        btnDelete.setEnabled(hasRecording);
    }






    private void startRecording() {
        if (getActivity() == null) return;
        filePath = getActivity().getExternalFilesDir(null).getAbsolutePath() + "/recorded_audio.3gp";
        recorder = new MediaRecorder();
        recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
        recorder.setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP);
        recorder.setOutputFile(filePath);
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);
        try {
            recorder.prepare();
            recorder.start();
            isRecording = true;
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(getContext(), "فشل بدء التسجيل", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopRecording() {
        if (!isRecording || recorder == null) return;
        try {
            recorder.stop();
            recorder.release();
            recorder = null;
            isRecording = false;
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void playRecording() {
        File f = new File(filePath);
        if (!f.exists()) {
            Toast.makeText(getContext(), "لا يوجد تسجيل للاستماع", Toast.LENGTH_SHORT).show();
            return;
        }
        if (mediaPlayer != null) {
            mediaPlayer.release();
            mediaPlayer = null;
        }
        try {
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(filePath);
            mediaPlayer.prepare();
            mediaPlayer.start();
            Toast.makeText(getContext(), "جاري التشغيل...", Toast.LENGTH_SHORT).show();
            mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    mp.release();
                    mediaPlayer = null;
                    if (getContext() != null) {
                        Toast.makeText(getContext(), "انتهى التشغيل", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(getContext(), "فشل التشغيل", Toast.LENGTH_SHORT).show();
        }
    }

    private void deleteRecording() {
        File f = new File(filePath);
        if (f.exists()) {
            if (f.delete()) {
                Toast.makeText(getContext(), "تم حذف التسجيل", Toast.LENGTH_SHORT).show();
                updatePlayDeleteState();
            } else {
                Toast.makeText(getContext(), "فشل حذف التسجيل", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(getContext(), "لا يوجد تسجيل للحذف", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (isRecording && recorder != null) {
            try {
                recorder.stop();
                recorder.release();
            } catch (Exception e) {
                e.printStackTrace();
            }
            recorder = null;
            isRecording = false;
        }
        if (mediaPlayer != null) {
            mediaPlayer.release();
            mediaPlayer = null;
        }
    }












}






