/*
 * Copyright (C) 2016 Jorge Ruesga
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.ruesga.rview.wizard;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.LinearLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.shape.MaterialShapes;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.transition.MaterialSharedAxis;
import com.ruesga.rview.rx.RxLoader;
import com.ruesga.rview.rx.RxLoaderManager;
import com.ruesga.rview.rx.RxLoaderObserver;
import com.ruesga.rview.rx.SafeObservable;
import com.ruesga.rview.wizard.databinding.ActivityWizardBinding;
import com.ruesga.rview.wizard.databinding.ActivityWizardHeaderBinding;

import java.util.ArrayList;
import java.util.concurrent.Callable;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.DrawableRes;
import androidx.annotation.Keep;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.core.util.Pair;
import androidx.databinding.BindingAdapter;
import androidx.databinding.DataBindingUtil;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.graphics.shapes.RoundedPolygon;
import androidx.transition.ChangeBounds;
import androidx.transition.TransitionManager;
import io.reactivex.Observable;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;

import static android.content.res.Configuration.ORIENTATION_PORTRAIT;

public abstract class WizardActivity extends AppCompatActivity {

    @Keep
    @SuppressWarnings("unused")
    public static class WizardWorkflow {
        public String title;
        public boolean hasBack;
        public boolean isBackEnabled;
        public String backLabel;
        public int backDrawable;
        public boolean hasForward;
        public boolean isForwardEnabled;
        public String forwardLabel;
        public int forwardDrawable;
        public boolean hasPageOptionsMenu;
        public boolean isInProgress;
        public boolean hasCancel;

        @BindingAdapter({"srcDrawable"})
        public static void setButtonResource(Button button, int resource) {
            final Context ctx = button.getContext();
            Drawable drawable = null;
            if (resource != 0) {
                drawable = ContextCompat.getDrawable(ctx, resource);
            }
            final MaterialButton materialButton = (MaterialButton) button;
            materialButton.setIcon(drawable);
            materialButton.setIconGravity(button.getId() == R.id.page_action_forward
                    ? MaterialButton.ICON_GRAVITY_TEXT_END
                    : MaterialButton.ICON_GRAVITY_TEXT_START);
        }
    }

    @Keep
    @SuppressWarnings("unused")
    public static class WorkFlowHandlers {
        private final WizardActivity mActivity;

        public WorkFlowHandlers(WizardActivity activity) {
            mActivity = activity;
        }

        public void onActionPressed(View view) {
            mActivity.performActionPressed(view);
        }

        public void onPageOptionsMenuPressed(View view) {
            if (!mActivity.mWorkflow.isInProgress) {
                mActivity.performShowPageOptionsMenu(view);
            }
        }
    }

    private static final String STATE_CURRENT_PAGE = "current_page";
    private static final String STATE_CURRENT_CHOOSER = "current_chooser";
    private static final String STATE_IS_IN_PROGRESS = "is_in_progress";

    private static final RoundedPolygon[] PAGE_SHAPES = {
            MaterialShapes.COOKIE_9, MaterialShapes.CLOVER_4,
            MaterialShapes.COOKIE_7, MaterialShapes.SUNNY};

    private final ArrayList<WizardPageFragment> mPages = new ArrayList<>();
    private boolean mArePagesConfigured;
    private boolean mIsActivityConfigured;

    private ActivityWizardBinding mBinding;
    private final WizardWorkflow mWorkflow = new WizardWorkflow();
    private FragmentManager mFragmentManager;
    private WizardPageFragment mCurrentPageFragment;
    private String mCurrentChooserFragmentTag;
    private int mCurrentPage = 0;
    private int mShownPage = 0;
    private boolean mHasStateSaved;
    private boolean mHasStateRestored;

    private Animator mHeaderAnimator;
    private boolean mIsHeaderAnimatorRunning;

    private int mMinHeroSize;
    private int mMaxHeroSize;
    private boolean mIsHeroSupported;
    private boolean mIsExtendedHeaderLayoutSupported;

    private final Bundle mData = new Bundle();

    private Pair<RxLoader<Boolean>,RxLoader<Boolean>>[] mLoaders;

    protected WizardActivity() {
    }

    @SuppressWarnings("unchecked")
    @Override
    protected final void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Handle the back navigation, or let the activity do the default one
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!performBackNavigation()) {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                }
            }
        });
        AppCompatDelegate.setCompatVectorFromResourcesEnabled(true);
        mFragmentManager = getSupportFragmentManager();

        // Load the wizard pages
        setupPages();
        mArePagesConfigured = true;
        if (mPages.isEmpty()) {
            Log.w(getTag(), "Wizard has no pages!!");
            finish();
            return;
        }
        if (savedInstanceState != null) {
            restoreInstance(savedInstanceState);
        }

        if (mCurrentPage < 0 || mCurrentPage >= mPages.size()) {
            performNavigateToPage(mCurrentPage);
            return;
        }


        // Configure the view
        final Resources res = getResources();
        mMinHeroSize = res.getDimensionPixelSize(R.dimen.wizard_min_hero_size);
        mMaxHeroSize = res.getDimensionPixelSize(R.dimen.wizard_max_hero_size);

        // Bind the views
        boolean isTablet = res.getBoolean(R.bool.config_isTablet);
        mIsExtendedHeaderLayoutSupported = !isTablet &&
                res.getConfiguration().orientation == ORIENTATION_PORTRAIT;
        // There isn't enough height for it in the landscape phones
        mIsHeroSupported = isTablet || mIsExtendedHeaderLayoutSupported;
        mBinding = DataBindingUtil.setContentView(this, R.layout.activity_wizard);
        mBinding.setHandlers(new WorkFlowHandlers(this));

        // Prepared the back and forward loaders
        mLoaders = new Pair[mPages.size()];
        RxLoaderManager loaderManager = RxLoaderManager.get(this);
        int i = 0;
        for (WizardPageFragment page : mPages) {
            Callable<Boolean> back = page.doBackAction();
            Callable<Boolean> forward = page.doForwardAction();
            RxLoader<Boolean> backLoader = null;
            if (back != null) {
                backLoader = loaderManager.create("lb" + i, actionObserver(back),
                        createActionObserver(i, false));
            }
            RxLoader<Boolean> forwardLoader = null;
            if (forward != null) {
                forwardLoader = loaderManager.create("lf" + i, actionObserver(forward),
                        createActionObserver(i, true));
            }
            mLoaders[i] = new Pair<>(backLoader, forwardLoader);
            i++;
        }

        // Navigate and draw page information
        if (mCurrentChooserFragmentTag != null) {
            WizardChooserFragment chooser = (WizardChooserFragment)
                    mFragmentManager.findFragmentByTag(mCurrentChooserFragmentTag);
            performOpenChooserPage(chooser);
            bindChooserWorkflow(chooser);
        } else {
            performNavigateToPage(mCurrentPage);
        }
        mIsActivityConfigured = true;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mBinding != null) {
            mBinding.unbind();
        }
        if (mHeaderAnimator != null && mIsHeaderAnimatorRunning) {
            mHeaderAnimator.cancel();
        }
        mHeaderAnimator = null;
    }

    @Override
    public void onResume() {
        super.onResume();
        mHasStateSaved = false;
    }

    public void restoreInstance(Bundle savedInstanceState) {
        if (mHasStateRestored) {
            return;
        }
        mCurrentPage = savedInstanceState.getInt(STATE_CURRENT_PAGE, 0);
        mCurrentChooserFragmentTag = savedInstanceState.getString(STATE_CURRENT_CHOOSER);
        mWorkflow.isInProgress = savedInstanceState.getBoolean(STATE_IS_IN_PROGRESS, false);
        for (WizardPageFragment page : mPages) {
            page.restoreState(this, savedInstanceState);
            final Bundle bundle = page.savedState();
            if (bundle != null) {
                mData.putAll(bundle);
            }
        }
        mHasStateSaved = false;
        mHasStateRestored = true;
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedState) {
        if (savedState != null) {
            super.onRestoreInstanceState(savedState);
            restoreInstance(savedState);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_CURRENT_PAGE, mCurrentPage);
        outState.putString(STATE_CURRENT_CHOOSER, mCurrentChooserFragmentTag);
        outState.putBoolean(STATE_IS_IN_PROGRESS, mWorkflow.isInProgress);
        savePagesState(outState);
        mHasStateSaved = true;
        mHasStateRestored = false;
    }

    public abstract void setupPages();

    public Intent onWizardFinished(Bundle savedState) {
        return null;
    }

    public final <T extends WizardPageFragment> void addPage(Class<T> page) {
        addPage(mPages.size(), page);
    }

    public final <T extends WizardPageFragment> void addPage(
            int index, Class<T> page) {
        checkPagesSetupStatus();
        WizardPageFragment fragment =
                (WizardPageFragment) mFragmentManager.findFragmentByTag(page.getSimpleName());
        mPages.add(index, fragment != null ? fragment : WizardPageFragment.newInstance(page));
    }

    public void showMessage(String message) {
        Snackbar.make(mBinding.pageContentLayout.pageContentRootView,
                message, Snackbar.LENGTH_LONG).show();
    }

    private String getTag() {
        return getClass().getSimpleName();
    }

    private boolean performBackNavigation() {
        if (mIsHeaderAnimatorRunning) {
            return true;
        }
        if (mCurrentChooserFragmentTag != null) {
            WizardChooserFragment chooser = (WizardChooserFragment)
                    mFragmentManager.findFragmentByTag(mCurrentChooserFragmentTag);
            performChooserClose(chooser, RESULT_CANCELED, null);
            return true;
        }
        if (mCurrentPageFragment != null && mCurrentPageFragment.hasBackAction()) {
            performNavigateToPage(--mCurrentPage);
            return true;
        }
        return false;
    }

    public void onValidationChanged(WizardPageFragment page) {
        if (page != mCurrentPageFragment) {
            // The page is still leaving the screen
            return;
        }
        mWorkflow.isBackEnabled = page.canPerformBackAction();
        mWorkflow.isForwardEnabled = page.canPerformForwardAction();
        mBinding.setWorkflow(mWorkflow);
    }

    void performOpenChooserPage(WizardChooserFragment chooser) {
        // Save the old fragment
        if (mCurrentPageFragment != null) {
            final Bundle bundle = mCurrentPageFragment.savedState();
            if (bundle != null) {
                mData.putAll(bundle);
            }
        }

        // Close the keyboard
        closeKeyboardIfNeeded();

        // Mark the parent page of the chooser
        chooser.setParentPage(mCurrentPage);

        // Navigate to chooser
        mCurrentChooserFragmentTag = chooser.getClass().getSimpleName();
        setTransitions(mCurrentPageFragment, chooser, true);
        FragmentTransaction transaction = mFragmentManager.beginTransaction()
                .setReorderingAllowed(false);
        if (mCurrentPageFragment != null) {
            transaction.remove(mCurrentPageFragment);
        }
        transaction.replace(R.id.page_content, chooser, mCurrentChooserFragmentTag);
        transaction.commit();

        updateHeader(chooser.getIcon(), MaterialShapes.COOKIE_6, false, chooser.getParentPage());

        // Bind the workflow
        bindChooserWorkflow(chooser);
    }

    void performChooserClose(WizardChooserFragment fragment, int resultCode, Intent data) {
        internalNavigateToPage(fragment.getParentPage(), fragment);
        mCurrentPageFragment.onChooserResult(resultCode, data);
        mCurrentChooserFragmentTag = null;
    }

    @SuppressLint("CommitTransaction")
    private void performNavigateToPage(int page) {
        if (page >= mPages.size()) {
            // End of wizard
            Bundle state = new Bundle();
            savePagesState(state);
            setResult(RESULT_OK, onWizardFinished(state));
            finish();
            return;
        } else if (page < 0) {
            // How we got here?
            setResult(RESULT_CANCELED);
            finish();
            return;
        }

        // Save the old fragment
        WizardPageFragment oldFragment = mCurrentPageFragment;
        if (mCurrentPageFragment != null) {
            final Bundle bundle = mCurrentPageFragment.savedState();
            if (bundle != null) {
                mData.putAll(bundle);
            }
        }

        internalNavigateToPage(page, oldFragment);
    }

    private void internalNavigateToPage(int page, Fragment oldFragment) {
        // And restore the state of current fragment
        mCurrentPageFragment = mPages.get(page);
        mCurrentPageFragment.restoreState(this, mData);

        if (!mCurrentPageFragment.canRequireKeyboard()) {
            closeKeyboardIfNeeded();
        }

        // Navigate to page. The choosers go back to the page that opened them
        setTransitions(oldFragment, mCurrentPageFragment,
                !(oldFragment instanceof WizardChooserFragment) && page >= mShownPage);
        mShownPage = page;
        FragmentTransaction transaction = mFragmentManager.beginTransaction()
                .setReorderingAllowed(false);
        if (oldFragment != null) {
            transaction.remove(oldFragment);
        }
        transaction.replace(R.id.page_content, mCurrentPageFragment,
                mCurrentPageFragment.getClass().getSimpleName());
        transaction.commit();

        updateHeader(mCurrentPageFragment.getPageIcon(), PAGE_SHAPES[page % PAGE_SHAPES.length],
                mCurrentPageFragment.hasExtendedHeader(), page);

        // Configure the workflow
        bindPageWorkflow(mCurrentPageFragment);
        mCurrentPage = page;
    }

    private void bindPageWorkflow(WizardPageFragment fragment) {
        mWorkflow.title = getSafeStringResource(fragment.getPageTitle());
        mWorkflow.hasBack = fragment.hasBackAction();
        mWorkflow.backLabel = getSafeStringResource(fragment.getBackActionLabel());
        mWorkflow.backDrawable = fragment.getBackActionDrawable();
        mWorkflow.isBackEnabled = fragment.canPerformBackAction();
        mWorkflow.hasForward = fragment.hasForwardAction();
        mWorkflow.forwardLabel = getSafeStringResource(fragment.getForwardActionLabel());
        mWorkflow.forwardDrawable = fragment.getForwardActionDrawable();
        mWorkflow.isForwardEnabled = fragment.canPerformForwardAction();
        mWorkflow.hasPageOptionsMenu = fragment.hasPageOptionsMenu();
        mWorkflow.hasCancel = false;
        mBinding.setWorkflow(mWorkflow);
    }

    private void bindChooserWorkflow(WizardChooserFragment fragment) {
        mWorkflow.title = getSafeStringResource(fragment.getTitle());
        mWorkflow.hasBack = false;
        mWorkflow.hasForward = fragment.hasAcceptButton();
        if (mWorkflow.hasForward) {
            mWorkflow.forwardDrawable = 0;
            mWorkflow.forwardLabel = getString(R.string.accept);
            mWorkflow.isForwardEnabled = fragment.isAcceptButtonEnabled();
        }
        mWorkflow.hasCancel = true;
        mWorkflow.hasPageOptionsMenu = false;
        mBinding.setWorkflow(mWorkflow);
    }

    private String getSafeStringResource(@StringRes int resource) {
        if (resource == 0) {
            return null;
        }
        return getString(resource);
    }

    private void checkPagesSetupStatus() {
        if (mArePagesConfigured) {
            throw new IllegalStateException("Pages can't no be modified after setup.");
        }
    }

    private void performShowPageOptionsMenu(View view) {
        if (mCurrentPageFragment != null && mCurrentPageFragment.hasPageOptionsMenu()) {
            PopupMenu popup = new PopupMenu(this, view, Gravity.BOTTOM);
            popup.inflate(mCurrentPageFragment.getPageOptionsMenu());
            popup.setOnMenuItemClickListener(
                    mCurrentPageFragment.getPageOptionsMenuOnItemClickListener());
            popup.show();
        }
    }

    /** Shows the icon and the step of a page (or of its chooser) */
    private void updateHeader(@DrawableRes int icon, RoundedPolygon shape,
            boolean extended, int page) {
        final ActivityWizardHeaderBinding header = mBinding.pageHeaderLayout;
        header.pageHero.setVisibility(
                icon == 0 || !mIsHeroSupported ? View.GONE : View.VISIBLE);
        if (icon != 0) {
            final ShapeDrawable background = MaterialShapes.createShapeDrawable(shape);
            background.getPaint().setColor(MaterialColors.getColor(header.pageHeroShape,
                    com.google.android.material.R.attr.colorPrimaryContainer));
            header.pageHeroShape.setBackground(background);
            header.pageHeroIcon.setImageResource(icon);
        }
        updateSteps(page);

        final int size = mIsExtendedHeaderLayoutSupported && extended
                ? mMaxHeroSize : mMinHeroSize;
        if (!mIsActivityConfigured) {
            // Nothing to animate from
            setHeroSize(size);
        } else if (mIsExtendedHeaderLayoutSupported) {
            mHeaderAnimator = createHeaderAnimation(
                    header.pageHero.getLayoutParams().height, size);
            mHeaderAnimator.start();
        }
    }

    private void setHeroSize(int size) {
        final ActivityWizardHeaderBinding header = mBinding.pageHeaderLayout;
        header.pageHero.getLayoutParams().width = size;
        header.pageHero.getLayoutParams().height = size;
        final int padding = Math.round(size * .27f);
        header.pageHeroIcon.setPadding(padding, padding, padding, padding);
        header.pageHero.requestLayout();
    }

    private void updateSteps(int page) {
        final LinearLayout steps = mBinding.pageHeaderLayout.pageSteps;
        final int count = mPages.size();
        if (count < 2) {
            steps.setVisibility(View.INVISIBLE);
            return;
        }

        final int size = getResources().getDimensionPixelSize(R.dimen.wizard_step_size);
        final int currentWidth = getResources().getDimensionPixelSize(
                R.dimen.wizard_current_step_width);
        final int done = MaterialColors.getColor(steps, androidx.appcompat.R.attr.colorPrimary);
        final int pending = MaterialColors.getColor(
                steps, com.google.android.material.R.attr.colorSurfaceContainerHighest);
        if (steps.getChildCount() == 0) {
            for (int i = 0; i < count; i++) {
                final GradientDrawable dot = new GradientDrawable();
                dot.setCornerRadius(size / 2f);
                final View step = new View(this);
                step.setBackground(dot);
                final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
                params.setMarginEnd(size);
                steps.addView(step, params);
            }
        } else {
            TransitionManager.beginDelayedTransition(steps, new ChangeBounds());
        }
        for (int i = 0; i < count; i++) {
            final View step = steps.getChildAt(i);
            ((GradientDrawable) step.getBackground()).setColor(i <= page ? done : pending);
            step.getLayoutParams().width = i == page ? currentWidth : size;
            step.requestLayout();
        }
        steps.setContentDescription(getString(R.string.wizard_step, page + 1, count));
    }

    private Animator createHeaderAnimation(int from, int to) {
        final View shape = mBinding.pageHeaderLayout.pageHeroShape;
        final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setInterpolator(new OvershootInterpolator(1.2f));
        animator.setDuration(400L);
        animator.addUpdateListener(animation -> {
            final float value = (Float) animation.getAnimatedValue();
            setHeroSize(Math.round(from + (to - from) * value));
            shape.setRotation(90f * (value - 1f));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(Animator animator) {
                mIsHeaderAnimatorRunning = true;
            }

            @Override
            public void onAnimationEnd(Animator animator) {
                mIsHeaderAnimatorRunning = false;
                if (mCurrentPageFragment != null) {
                    onValidationChanged(mCurrentPageFragment);
                }
            }
        });
        return animator;
    }

    /** Slides the pages in the direction of the navigation */
    private void setTransitions(@Nullable Fragment from, Fragment to, boolean forward) {
        if (from != null) {
            from.setExitTransition(new MaterialSharedAxis(MaterialSharedAxis.X, forward));
        }
        to.setEnterTransition(mIsActivityConfigured
                ? new MaterialSharedAxis(MaterialSharedAxis.X, forward) : null);
    }

    public void closeKeyboardIfNeeded() {
        View view = this.getCurrentFocus();
        if (view != null) {
            InputMethodManager inputMethodManager =
                    (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            inputMethodManager.hideSoftInputFromWindow(view.getWindowToken(), 0);

            // Otherwise the keyboard remains attached to a field that is leaving the screen, and
            // consumes the back events
            mBinding.pageContentLayout.pageContentRootView.requestFocus();
        }
    }

    private void performActionPressed(View v) {
        if (mIsHeaderAnimatorRunning) {
            return;
        }

        final boolean forward = v.getId() == R.id.page_action_forward;
        final boolean cancel = v.getId() == R.id.page_action_cancel;

        // Check if there is an opened chooser
        if (mCurrentChooserFragmentTag != null){
            if (cancel) {
                WizardChooserFragment chooser = (WizardChooserFragment)
                        mFragmentManager.findFragmentByTag(mCurrentChooserFragmentTag);
                chooser.cancel();
                return;
            }
            if (forward) {
                WizardChooserFragment chooser = (WizardChooserFragment)
                        mFragmentManager.findFragmentByTag(mCurrentChooserFragmentTag);
                chooser.close();
                return;
            }
        }

        // Check that all field are validated, before continue. This should
        // be passed before getting here, but...
        if (forward) {
            mCurrentPageFragment.triggerAllValidators(null);
            if (!mCurrentPageFragment.canPerformForwardAction()) {
                mWorkflow.isForwardEnabled = false;
                mBinding.setWorkflow(mWorkflow);
                return;
            }
        }

        // Determine if need to do some operation before continue with the
        RxLoader<Boolean> loader= null;
        if (mCurrentPage < mLoaders.length) {
            loader = forward ? mLoaders[mCurrentPage].second : mLoaders[mCurrentPage].first;
        }
        if (loader != null) {
            loader.clear();
            loader.restart();
        } else {
            // Run directly
            doPerformActionPressed(forward);
        }
    }

    private Observable<Boolean> actionObserver(Callable<Boolean> call) {
        return SafeObservable.fromNullCallable(call)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doOnSubscribe(disposable -> changeInProgressStatus(true))
                .doOnTerminate(() -> changeInProgressStatus(false));
    }

    private RxLoaderObserver<Boolean> createActionObserver(
            final int pageIndex, final boolean forward) {
        return new RxLoaderObserver<Boolean>() {
            @Override
            public void onNext(Boolean result) {
                if (mIsActivityConfigured && !mHasStateSaved) {
                    consumeActionResult(pageIndex, forward);
                    if (Boolean.TRUE.equals(result) && mCurrentPage == pageIndex) {
                        doPerformActionPressed(forward);
                    }
                }
            }

            @Override
            public void onError(Throwable e) {
                consumeActionResult(pageIndex, forward);
                if (mCurrentPage == pageIndex) {
                    if (forward) {
                        mWorkflow.isForwardEnabled = false;
                    } else {
                        mWorkflow.isBackEnabled = false;
                    }
                    if (mBinding != null) {
                        mBinding.setWorkflow(mWorkflow);
                    }
                }
            }
        };
    }

    // The loaders deliver their last result again when the activity is recreated, which would
    // navigate once more. Forget the result once it was handled
    private void consumeActionResult(int pageIndex, boolean forward) {
        if (mLoaders != null && pageIndex >= 0 && pageIndex < mLoaders.length) {
            RxLoader<Boolean> loader = forward
                    ? mLoaders[pageIndex].second : mLoaders[pageIndex].first;
            if (loader != null) {
                loader.clear();
            }
        }
    }

    private void doPerformActionPressed(boolean forward) {
        performNavigateToPage(forward ? ++mCurrentPage : --mCurrentPage);
    }

    public void changeInProgressStatus(boolean inProgress) {
        mWorkflow.isInProgress = inProgress;
        mBinding.setWorkflow(mWorkflow);
    }

    private void savePagesState(Bundle outState) {
        for (WizardPageFragment page : mPages) {
            Bundle bundle = page.savedState();
            if (bundle != null) {
                outState.putAll(bundle);
            }
        }
    }
}
