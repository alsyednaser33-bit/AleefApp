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

import java.util.ArrayList;
import java.util.Random;


public class HomeFragment extends Fragment {

    // TODO: Rename parameter arguments, choose names that match





    View view;
    Button myButton;
    TextView myText;
     Button btnRecord;

     private MediaRecorder recorder;
     private String filePath;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {

        view = inflater.inflate(R.layout.fragment_home, container, false);

        if (ContextCompat.checkSelfPermission(getActivity(),
                Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    1
            );
        }



        myButton=view.findViewById(R.id.myButton);
         myText = view.findViewById(R.id.myText);
         btnRecord = view.findViewById(R.id.btnRecord);






        ArrayList<String>   arrWord=new ArrayList<>();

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





        myButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {

                Random r =new Random();

                int x = r.nextInt(arrWord.size() );

                myText.setText(arrWord.get(x));

            }
        });




        btnRecord.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {

                startRecording();

            }
        });















        return  view;
    }





    private void startRecording() {

        filePath = getActivity().getExternalFilesDir(null).getAbsolutePath() + "/recorded_audio.3gp";

        recorder = new MediaRecorder();
        recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
        recorder.setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP);
        recorder.setOutputFile(filePath);
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);

        try {
            recorder.prepare();
            recorder.start();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }




    



}