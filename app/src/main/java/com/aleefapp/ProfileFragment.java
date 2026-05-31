/**
 * شاشة البروفايل — تسجيل دخول، إنشاء حساب، صورة شخصية، وتسجيل خروج.
 * إذا مش مسجّل بيظهر نموذج auth؛ إذا مسجّل بيظهر الاسم والإيميل والصورة.
 * الرفع: معرض أو كاميرا، ضغط، حفظ محلي فوري، بعدين سحابة عبر AppwriteAuthManager.
 */
package com.aleefapp;

import android.Manifest;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;

import com.aleefapp.auth.AppwriteAuthManager;
import com.aleefapp.auth.ProfileImageHelper;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.File;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * قطعة واجهة الحساب — كل شغلة الشبكة على executor عشان الواجهة ما تتجمد.
 */
public class ProfileFragment extends Fragment {

    /** تاغ اللوق */
    private static final String TAG = "AleefProfile";

    /** مدير Appwrite للجلسة والبروفايل */
    private AppwriteAuthManager auth;
    /** خيط واحد لطلبات login/upload */
    private ExecutorService executor;

    /** قسم النموذج: إيميل وكلمة سر */
    private LinearLayout authSection;
    /** قسم البروفايل بعد الدخول */
    private LinearLayout profileSection;
    /** حقل الاسم — بس بوضع التسجيل */
    private TextInputLayout tilAuthName;
    /** تأكيد كلمة السر — تسجيل فقط */
    private TextInputLayout tilAuthPasswordConfirm;
    private TextInputEditText etAuthName;
    private TextInputEditText etAuthEmail;
    private TextInputEditText etAuthPassword;
    private TextInputEditText etAuthPasswordConfirm;
    /** زر دخول أو تسجيل */
    private MaterialButton btnAuthPrimary;
    /** يبدّل بين login و register */
    private MaterialButton btnAuthToggleMode;
    /** صورة المستخدم */
    private ImageView ivProfileAvatar;
    private TextView tvProfileName;
    private TextView tvProfileEmail;
    private MaterialButton btnPickGallery;
    private MaterialButton btnPickCamera;
    private MaterialButton btnLogout;
    /** دائرة تحميل وقت الشبكة */
    private ProgressBar profileProgress;

    /** true = نموذج تسجيل جديد؛ false = دخول */
    private boolean registerMode;
    /** نجلب من السحابة مرة واحدة بس في هاي الجلسة — مش كل onResume */
    private boolean remoteRefreshDone;
    /** Uri صورة الكاميرا لـ TakePicture */
    private Uri cameraPhotoUri;
    /** ملف الكاميرا في cache */
    private File cameraPhotoFile;

    /** يفتح المعرض ويرجع Uri للصورة */
    private final ActivityResultLauncher<String> galleryLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    uploadImageUri(uri);
                }
            });

    /** يلتقط صورة ويرجع success */
    private final ActivityResultLauncher<Uri> cameraLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (success && cameraPhotoUri != null) {
                    uploadImageUri(cameraPhotoUri);
                }
            });

    /** يطلب إذن CAMERA قبل الكاميرا */
    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    launchCamera();
                } else {
                    toast(R.string.profile_camera_denied);
                }
            });

    /**
     * ينفخ layout البروفايل.
     */
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    /**
     * يربط العناصر، الهيدر، والأزرار ويعرض auth أو profile حسب الجلسة.
     */
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        auth = AppwriteAuthManager.getInstance(requireContext());
        executor = Executors.newSingleThreadExecutor();

        UiInsets.bindScreenHeader(
                view,
                R.id.profileRoot,
                R.string.profile_screen_title,
                R.string.profile_screen_subtitle);

        remoteRefreshDone = false;
        bindViews(view);
        setupAuthUi();
        refreshUi(false);
    }

    /**
     * أول مرة مسجّل نسحب من السحابة؛ بعدين محلي بس عشان ما نعبّث الشبكة.
     */
    @Override
    public void onResume() {
        super.onResume();
        if (auth == null || getView() == null) return;
        if (!remoteRefreshDone && auth.isLoggedIn()) {
            remoteRefreshDone = true;
            refreshUi(true);
        } else {
            refreshUi(false);
        }
    }

    /**
     * findViewById لكل عناصر الشاشة.
     */
    private void bindViews(View view) {
        authSection = view.findViewById(R.id.authSection);
        profileSection = view.findViewById(R.id.profileSection);
        tilAuthName = view.findViewById(R.id.tilAuthName);
        tilAuthPasswordConfirm = view.findViewById(R.id.tilAuthPasswordConfirm);
        etAuthName = view.findViewById(R.id.etAuthName);
        etAuthEmail = view.findViewById(R.id.etAuthEmail);
        etAuthPassword = view.findViewById(R.id.etAuthPassword);
        etAuthPasswordConfirm = view.findViewById(R.id.etAuthPasswordConfirm);
        btnAuthPrimary = view.findViewById(R.id.btnAuthPrimary);
        btnAuthToggleMode = view.findViewById(R.id.btnAuthToggleMode);
        ivProfileAvatar = view.findViewById(R.id.ivProfileAvatar);
        tvProfileName = view.findViewById(R.id.tvProfileName);
        tvProfileEmail = view.findViewById(R.id.tvProfileEmail);
        btnPickGallery = view.findViewById(R.id.btnPickGallery);
        btnPickCamera = view.findViewById(R.id.btnPickCamera);
        btnLogout = view.findViewById(R.id.btnLogout);
        profileProgress = view.findViewById(R.id.profileProgress);

        // البطاقة مقوّسة من الـ XML — ما نحتاج clip يدوي
    }

    /**
     * مستمعات الأزرار: auth، خروج، معرض، كاميرا، ضغطة على الصورة.
     */
    private void setupAuthUi() {
        btnAuthPrimary.setOnClickListener(v -> submitAuth());
        btnAuthToggleMode.setOnClickListener(v -> {
            registerMode = !registerMode;
            updateAuthModeUi();
        });
        btnLogout.setOnClickListener(v -> {
            setLoading(true);
            executor.execute(() -> {
                AppwriteAuthManager.AuthResult result = auth.logout();
                requireActivity().runOnUiThread(() -> {
                    setLoading(false);
                    toast(result.message);
                    remoteRefreshDone = false;
                    refreshUi(false);
                });
            });
        });
        btnPickGallery.setOnClickListener(v -> galleryLauncher.launch("image/*"));
        btnPickCamera.setOnClickListener(v -> requestCameraAndLaunch());
        ivProfileAvatar.setOnClickListener(v -> showPhotoPickerDialog());
    }

    /**
     * حوار: معرض أو كاميرا لتغيير الصورة.
     */
    private void showPhotoPickerDialog() {
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.profile_change_photo)
                .setItems(new CharSequence[]{
                        getString(R.string.profile_from_gallery),
                        getString(R.string.profile_from_camera)
                }, (d, which) -> {
                    if (which == 0) {
                        galleryLauncher.launch("image/*");
                    } else {
                        requestCameraAndLaunch();
                    }
                })
                .show();
    }

    /**
     * يتحقق من إذن الكاميرا — إذا موجود يفتحها وإلا يطلب الإذن.
     */
    private void requestCameraAndLaunch() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            launchCamera();
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    /**
     * يجهّز ملف مؤقت و Uri ويشغّل TakePicture contract.
     */
    private void launchCamera() {
        try {
            cameraPhotoFile = new File(requireContext().getCacheDir(),
                    "profile_" + System.currentTimeMillis() + ".jpg");
            cameraPhotoUri = FileProvider.getUriForFile(
                    requireContext(),
                    "com.aleefapp.fileprovider",
                    cameraPhotoFile);
            cameraLauncher.launch(cameraPhotoUri);
        } catch (Exception e) {
            toast(R.string.profile_camera_error);
        }
    }

    /**
     * يتحقق من الحقول وينفّذ login أو register على الخيط.
     */
    private void submitAuth() {
        String email = textOf(etAuthEmail);
        String password = textOf(etAuthPassword);
        String passwordConfirm = textOf(etAuthPasswordConfirm);
        String name = textOf(etAuthName);

        if (email.isEmpty() || password.isEmpty()) {
            toast(R.string.auth_fill_required);
            return;
        }
        if (registerMode && name.isEmpty()) {
            toast(R.string.auth_name_required);
            return;
        }
        if (registerMode && !password.equals(passwordConfirm)) {
            toast(R.string.auth_password_mismatch);
            return;
        }

        setLoading(true);
        executor.execute(() -> {
            AppwriteAuthManager.AuthResult result = registerMode
                    ? auth.register(name, email, password)
                    : auth.login(email, password);
            requireActivity().runOnUiThread(() -> {
                setLoading(false);
                toast(result.message);
                if (result.success) {
                    remoteRefreshDone = false;  // بعد دخول نجيب بروفايل من السحابة مرة
                    refreshUi(true);
                }
            });
        });
    }

    /**
     * يبدّل بين قسم auth وقسم profile؛ إذا refreshRemote يجيب حساب ومستند من Appwrite.
     */
    private void refreshUi(boolean refreshRemote) {
        if (!auth.isLoggedIn()) {
            authSection.setVisibility(View.VISIBLE);
            profileSection.setVisibility(View.GONE);
            registerMode = false;
            updateAuthModeUi();
            return;
        }

        authSection.setVisibility(View.GONE);
        profileSection.setVisibility(View.VISIBLE);
        bindProfileFields();
        loadAvatar(false);

        if (!refreshRemote) {
            return;
        }

        setLoading(true);
        executor.execute(() -> {
            auth.refreshAccount();
            // نحاول نجيب الصورة من مستند profiles (base64)
            auth.loadProfileDocument();

            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                setLoading(false);
                if (!auth.isLoggedIn()) {
                    refreshUi(false);
                    return;
                }
                bindProfileFields();
                if (auth.hasLocalAvatar()) {
                    showAvatarFromFile(auth.getLocalAvatarFile());
                }
            });
        });
    }

    /** يحط الاسم والإيميل على النصوص — شرطة إذا فاضي */
    private void bindProfileFields() {
        tvProfileName.setText(nullToDash(auth.getName()));
        tvProfileEmail.setText(nullToDash(auth.getEmail()));
    }

    /** يظهر/يخفي حقول التسجيل ويغيّر نص الأزرار */
    private void updateAuthModeUi() {
        if (registerMode) {
            tilAuthName.setVisibility(View.VISIBLE);
            tilAuthPasswordConfirm.setVisibility(View.VISIBLE);
            btnAuthPrimary.setText(R.string.auth_register);
            btnAuthToggleMode.setText(R.string.auth_switch_to_login);
        } else {
            tilAuthName.setVisibility(View.GONE);
            tilAuthPasswordConfirm.setVisibility(View.GONE);
            etAuthPasswordConfirm.setText("");
            btnAuthPrimary.setText(R.string.auth_login);
            btnAuthToggleMode.setText(R.string.auth_switch_to_register);
        }
    }

    /**
     * يعرض الصورة المحلية إن وُجدت؛ إذا لا و tryRemoteDownload — ينزل من storage أو prefs.
     */
    private void loadAvatar(boolean tryRemoteDownload) {
        File localFile = auth.getLocalAvatarFile();
        if (auth.hasLocalAvatar()) {
            showAvatarFromFile(localFile);
            return;
        }

        // ما في صورة على الجهاز — placeholder
        if (!tryRemoteDownload || !auth.isLoggedIn()) {
            ivProfileAvatar.setImageResource(android.R.drawable.ic_menu_camera);
            return;
        }

        // نشبك وننزل — storage أولاً بعدين account prefs
        executor.execute(() -> {
            auth.downloadAvatarToLocal();
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                if (auth.hasLocalAvatar()) {
                    showAvatarFromFile(auth.getLocalAvatarFile());
                } else {
                    ivProfileAvatar.setImageResource(android.R.drawable.ic_menu_camera);
                }
            });
        });
    }

    /** Glide من ملف محلي — بدون كاش عشان التحديث يبان هسه */
    private void showAvatarFromFile(File file) {
        if (!isAdded() || file == null || !file.exists()) {
            ivProfileAvatar.setImageResource(android.R.drawable.ic_menu_camera);
            return;
        }
        Log.d(TAG, "showAvatarFromFile size=" + file.length());
        Glide.with(requireContext())
                .load(file)
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .skipMemoryCache(true)
                .placeholder(android.R.drawable.ic_menu_camera)
                .error(android.R.drawable.ic_menu_camera)
                .centerCrop()
                .into(ivProfileAvatar);
    }

    /**
     * مسار الرفع الكامل: معاينة → قراءة → ضغط → حفظ محلي → uploadProfileImage.
     */
    private void uploadImageUri(Uri uri) {
        Log.d(TAG, "uploadImageUri start");
        showLocalPreview(uri);   // الطفل يشوف الصورة قبل ما تخلص الشبكة
        setLoading(true);
        executor.execute(() -> {
            try {
                byte[] raw = readUriBytes(uri);
                Log.d(TAG, "read bytes=" + raw.length);
                byte[] compressed = ProfileImageHelper.compressForUpload(raw);
                Log.d(TAG, "compressed bytes=" + compressed.length);

                // منيح للتجربة: نحفظ على الجهاز ونحدّث الصورة قبل رد السيرفر
                try {
                    com.aleefapp.auth.ProfileImageHelper.saveLocalAvatar(requireContext(), compressed);
                    if (isAdded()) {
                        requireActivity().runOnUiThread(() -> showAvatarFromFile(auth.getLocalAvatarFile()));
                    }
                } catch (Exception localEx) {
                    Log.e(TAG, "local save before upload failed", localEx);
                }

                // هسه نرفع لـ Appwrite — ممكن ياخذ شوية
                String fileName = "profile_" + System.currentTimeMillis() + ".jpg";
                AppwriteAuthManager.AuthResult result =
                        auth.uploadProfileImage(compressed, fileName, "image/jpeg");
                Log.d(TAG, "upload result=" + result.success + " msg=" + result.message);

                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    setLoading(false);
                    toast(result.message);
                    // حتى لو السحابة بطيئة — الصورة المحلية أهم للواجهة
                    if (auth.hasLocalAvatar()) {
                        showAvatarFromFile(auth.getLocalAvatarFile());
                    }
                });
            } catch (Exception e) {
                Log.e(TAG, "uploadImageUri failed", e);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    setLoading(false);
                    toast(e.getMessage() != null ? e.getMessage() : getString(R.string.profile_upload_error));
                    if (auth.hasLocalAvatar()) {
                        showAvatarFromFile(auth.getLocalAvatarFile());
                    }
                });
            }
        });
    }

    /** معاينة سريعة من Uri قبل الضغط */
    private void showLocalPreview(Uri uri) {
        if (!isAdded() || uri == null) return;
        Glide.with(requireContext())
                .load(uri)
                .centerCrop()
                .placeholder(android.R.drawable.ic_menu_camera)
                .into(ivProfileAvatar);
    }

    /** يقرأ بايتات الصورة من content resolver */
    private byte[] readUriBytes(Uri uri) throws Exception {
        try (InputStream in = requireContext().getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IllegalStateException("تعذّر قراءة الصورة");
            }
            return ProfileImageHelper.readStream(in);
        }
    }

    /** يعطّل الأزرار ويظهر/يخفي الـ progress */
    private void setLoading(boolean loading) {
        profileProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
        btnAuthPrimary.setEnabled(!loading);
        btnLogout.setEnabled(!loading);
        btnPickCamera.setEnabled(!loading);
        btnPickGallery.setEnabled(!loading);
    }

    /** نص الحقل مtrim — فاضي إذا null */
    private static String textOf(TextInputEditText et) {
        return et.getText() != null ? et.getText().toString().trim() : "";
    }

    /** شرطة طويلة إذا القيمة null أو فاضية */
    private static String nullToDash(String s) {
        return s != null && !s.isEmpty() ? s : "—";
    }

    private void toast(int resId) {
        Toast.makeText(requireContext(), resId, Toast.LENGTH_SHORT).show();
    }

    private void toast(String msg) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
    }

    /**
     * لازم نوقف الـ executor لما الـ view يندمر — ما يضل شغّال بالخلفية.
     */
    @Override
    public void onDestroyView() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        super.onDestroyView();
    }
}
