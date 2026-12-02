import { beforeEach, describe, expect, it, vi } from "vitest";
import { createPinia, setActivePinia } from "pinia";

vi.mock("vue-router", () => ({
  useRoute: () => ({
    params: {
      experimentId: "1",
      conditionId: "10",
      treatmentId: "100",
      assessmentId: "500",
      participantId: "1"
    }
  })
}));

vi.mock("@/services", () => ({
  assessmentService: {
    fetchAssessment: vi.fn()
  },
  submissionService: {
    studentResponse: vi.fn(),
    updateSubmissions: vi.fn(),
    updateQuestionSubmissions: vi.fn(),
    downloadAnswerFileSubmission: vi.fn()
  },
  apiService: {
    reportStep: vi.fn()
  }
}));

import {
  assessmentService,
  submissionService
} from "@/services";
import { experiment as experimentModule } from "@/store/experiment.module";
import { participants as participantsModule } from "@/store/participants.module";
import { api as apiModule } from "@/store/api.module";
import { assessment as assessmentModule } from "@/store/assessment.module";
import { mountComponent } from "@/test-utils/mount";
import PageLoading from "@/components/PageLoading.vue";
import StudentSubmissionGrading from "./StudentSubmissionGrading.vue";

function flushPromises() {
  return new Promise(resolve => setTimeout(resolve));
}

const assessmentFixture = {
  assessmentId: 500,
  maxPoints: 10,
  questions: [
    {
      questionId: 1,
      questionType: "MC",
      points: 5,
      questionOrder: 1,
      html: "Pick the right one",
      answers: [
        { answerId: 11, correct: true, html: "Correct answer" },
        { answerId: 12, correct: false, html: "Wrong answer" }
      ]
    },
    {
      questionId: 2,
      questionType: "ESSAY",
      points: 5,
      questionOrder: 2,
      html: "Explain yourself"
    }
  ],
  submissions: [
    {
      submissionId: 900,
      participantId: 1,
      dateSubmitted: 2000,
      gradeOverridden: false,
      totalAlteredGrade: 8,
      alteredCalculatedGrade: 8,
      assessmentId: 500,
      conditionId: 10,
      treatmentId: 100,
      experimentId: 1
    },
    {
      submissionId: 901,
      participantId: 1,
      dateSubmitted: 1000,
      gradeOverridden: false,
      totalAlteredGrade: 5,
      alteredCalculatedGrade: 5,
      assessmentId: 500,
      conditionId: 10,
      treatmentId: 100,
      experimentId: 1
    }
  ]
};

const studentResponseFixture = [
  {
    questionId: 1,
    questionSubmissionId: 21,
    answerSubmissionDtoList: [{ answerId: 12, answerSubmissionId: 31 }],
    alteredGrade: 0,
    calculatedPoints: 0
  },
  {
    questionId: 2,
    questionSubmissionId: 22,
    answerSubmissionDtoList: [
      { response: "My essay answer", answerSubmissionId: 32 }
    ],
    alteredGrade: null,
    calculatedPoints: 0
  }
];

describe("StudentSubmissionGrading", () => {
  let pinia;

  beforeEach(() => {
    pinia = createPinia();
    setActivePinia(pinia);

    experimentModule().setExperiment({ experimentId: 1 });
    participantsModule().participants = [
      { participantId: "1", user: { displayName: "Alice Smith" } }
    ];

    vi.clearAllMocks();

    assessmentService.fetchAssessment.mockResolvedValue({
      data: assessmentFixture
    });
    submissionService.studentResponse.mockResolvedValue({
      data: studentResponseFixture
    });
    submissionService.updateSubmissions.mockResolvedValue({ status: 200 });
    submissionService.updateQuestionSubmissions.mockResolvedValue({
      status: 200
    });
  });

  function mount() {
    return mountComponent(StudentSubmissionGrading, { pinia });
  }

  it("fetches the assessment for the routed experiment/condition/treatment on mount", async () => {
    mount();
    await flushPromises();

    expect(assessmentService.fetchAssessment).toHaveBeenCalledWith(
      1, "10", "100", "500"
    );
  });

  it("shows the participant's name in the header", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(wrapper.text()).toContain("Alice Smith's response");
  });

  it("auto-selects the latest submission and loads its student response", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();

    expect(submissionService.studentResponse).toHaveBeenCalledWith(
      1, "10", "100", "500", 900
    );
    expect(wrapper.vm.selectedSubmissionId).toBe(900);
  });

  // Grading students of the same assignment one after another leaves
  // assessmentStore.assessment holding the PREVIOUS student's fetch when this one
  // mounts - stale, but for the same assessment, so SubmissionSelector.vue's
  // immediate auto-select watcher can see a non-empty (if wrong-participant) list
  // and fire before this component's own fetchAssessment/initAttempts have run,
  // landing its response on a throwaway fallback object instead of the real one
  it("still loads the response when the submission selector auto-selects before this component's own fetch resolves", async () => {
    assessmentModule().assessment = assessmentFixture;

    let resolveFetch;
    assessmentService.fetchAssessment.mockReturnValue(
      new Promise(resolve => {
        resolveFetch = resolve;
      })
    );

    const wrapper = mount();
    await wrapper.vm.$nextTick();

    // the auto-select already fired and its (now-stale-by-the-time-it-lands) fetch
    // is in flight, before this component's own fetchAssessment has resolved at all
    expect(submissionService.studentResponse).toHaveBeenCalledWith(
      1, "10", "100", "500", 900
    );

    resolveFetch({ data: assessmentFixture });
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(wrapper.vm.currentAttempt.loaded).toBe(true);
    expect(wrapper.vm.currentAttempt.studentResponse).toEqual(studentResponseFixture);
    expect(wrapper.text()).toContain("Correct Response");
  });

  // switching to attempt B, then back to the already-loaded attempt A before B's
  // response arrives used to write B's answers and scores onto A
  it("keeps each attempt's own response when the instructor switches attempts mid-load", async () => {
    const attemptBResponse = [
      { ...studentResponseFixture[0], alteredGrade: 4, calculatedPoints: 4 },
      studentResponseFixture[1]
    ];

    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();

    expect(wrapper.vm.currentAttempt.submissionId).toBe(900);
    expect(wrapper.vm.currentAttempt.loaded).toBe(true);

    let resolveB;
    submissionService.studentResponse.mockReturnValueOnce(
      new Promise(resolve => {
        resolveB = resolve;
      })
    );

    const selector = wrapper.findComponent({ name: "SubmissionSelector" });

    selector.vm.$emit("select", 901);
    await wrapper.vm.$nextTick();

    expect(submissionService.studentResponse).toHaveBeenLastCalledWith(
      1, "10", "100", "500", 901
    );

    selector.vm.$emit("select", 900);
    await wrapper.vm.$nextTick();

    resolveB({ data: attemptBResponse });
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(wrapper.vm.currentAttempt.submissionId).toBe(900);
    expect(wrapper.vm.currentAttempt.studentResponse).toEqual(studentResponseFixture);
    expect(wrapper.vm.currentAttempt.calculatedGrade.grade).toBe(0);

    const callsBeforeReselect = submissionService.studentResponse.mock.calls.length;

    selector.vm.$emit("select", 901);
    await wrapper.vm.$nextTick();
    await flushPromises();

    // B was filled while A was showing, so reselecting it doesn't refetch
    expect(submissionService.studentResponse).toHaveBeenCalledTimes(callsBeforeReselect);
    expect(wrapper.vm.currentAttempt.submissionId).toBe(901);
    expect(wrapper.vm.currentAttempt.loaded).toBe(true);
    expect(wrapper.vm.currentAttempt.studentResponse).toEqual(attemptBResponse);
    expect(wrapper.vm.currentAttempt.calculatedGrade.grade).toBe(4);

    await wrapper.vm.saveExit();
    await flushPromises();

    expect(submissionService.updateSubmissions).toHaveBeenCalledWith(
      1, 10, 100, 500,
      expect.arrayContaining([
        expect.objectContaining({ submissionId: 900, alteredCalculatedGrade: 0 }),
        expect.objectContaining({ submissionId: 901, alteredCalculatedGrade: 4 })
      ])
    );
  });

  it("leaves an attempt unloaded when its response fetch fails, and fetches it again when it's reselected", async () => {
    submissionService.studentResponse.mockRejectedValue(new Error("network down"));

    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();

    expect(submissionService.studentResponse).toHaveBeenCalledWith(
      1, "10", "100", "500", 900
    );
    expect(wrapper.vm.currentAttempt.submissionId).toBe(900);
    expect(wrapper.vm.currentAttempt.loaded).toBe(false);
    expect(wrapper.vm.currentAttempt.studentResponse).toEqual([]);
    expect(wrapper.vm.currentAttempt.questionScoreMap).toEqual([]);

    submissionService.studentResponse.mockResolvedValue({
      data: studentResponseFixture
    });

    const selector = wrapper.findComponent({ name: "SubmissionSelector" });

    selector.vm.$emit("select", 901);
    await wrapper.vm.$nextTick();
    await flushPromises();

    submissionService.studentResponse.mockClear();

    selector.vm.$emit("select", 900);
    await wrapper.vm.$nextTick();
    await flushPromises();

    expect(submissionService.studentResponse).toHaveBeenCalledTimes(1);
    expect(submissionService.studentResponse).toHaveBeenCalledWith(
      1, "10", "100", "500", 900
    );
    expect(wrapper.vm.currentAttempt.submissionId).toBe(900);
    expect(wrapper.vm.currentAttempt.loaded).toBe(true);
    expect(wrapper.vm.currentAttempt.studentResponse).toEqual(studentResponseFixture);
  });

  it("computes a calculated grade of 0 for an attempt with no question scores", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();

    const attempt = { calculatedGrade: { grade: 7, touched: false } };

    wrapper.vm.updateCalculatedGrade(attempt);

    expect(attempt.calculatedGrade.grade).toBe(0);
  });

  it("computes the calculated grade from only the numeric question scores", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();

    const attempt = {
      calculatedGrade: { grade: 0, touched: false },
      questionScoreMap: { 1: "3", 2: null, 3: "not a number", 4: 1.5 }
    };

    wrapper.vm.updateCalculatedGrade(attempt);

    expect(attempt.calculatedGrade.grade).toBe(4.5);
  });

  it("marks the correct answer and the (incorrect) student response for an MC question", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(wrapper.text()).toContain("Correct Response");
    expect(wrapper.text()).toContain("Student Response");
    expect(wrapper.find(".wrong-answer").exists()).toBe(true);

    const radios = wrapper.findAll(".radio-button input[type=radio]");
    const checkedValues = radios.filter(r => r.element.checked).map(r => r.element.value);
    expect(checkedValues).toEqual(["12"]);
  });

  it("does not mark the correct answer as wrong when the student selected it", async () => {
    submissionService.studentResponse.mockResolvedValue({ data: [
      {
        questionId: 1,
        questionSubmissionId: 21,
        answerSubmissionDtoList: [{ answerId: 11, answerSubmissionId: 31 }],
        alteredGrade: 5,
        calculatedPoints: 5
      },
      studentResponseFixture[1]
    ] });

    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(wrapper.find(".correct-answer").exists()).toBe(true);
    expect(wrapper.find(".wrong-answer").exists()).toBe(false);
  });

  it("flags the ungraded essay question with a manual-grade chip and notice", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(wrapper.find(".ungraded-essay-question-chip").exists()).toBe(true);
    expect(wrapper.text()).toContain("Please grade");
    expect(wrapper.text()).toContain("short answer responses (2)");
  });

  // essays are rich text now; the response used to be printed as text, tags and all
  it("shows an essay response with its formatting, read only", async () => {
    const essayAnswer = studentResponseFixture[1].answerSubmissionDtoList[0];

    essayAnswer.response = "<p>My <strong>essay</strong> answer</p>";

    try {
      const wrapper = mount();
      await flushPromises();
      await wrapper.vm.$nextTick();
      await flushPromises();
      await wrapper.vm.$nextTick();

      const response = wrapper.findComponent({ name: "TipTapEditor" });

      expect(response.props("readOnly")).toBe(true);
      expect(response.props("content")).toBe("<p>My <strong>essay</strong> answer</p>");
      expect(wrapper.text()).not.toContain("<strong>");
    } finally {
      essayAnswer.response = "My essay answer";
    }
  });

  it("shows an essay response saved as plain text as paragraphs", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(wrapper.findComponent({ name: "TipTapEditor" }).props("content")).toBe("<p>My essay answer</p>");
  });

  it("shows the calculated score by default and switches to override on click", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(wrapper.text()).toContain("Calculated Score");
    expect(wrapper.text()).toContain("0/10");

    await wrapper.find(".col-score-toggle a").trigger("click");
    await wrapper.vm.$nextTick();

    expect(wrapper.text()).toContain("Override Score");
    expect(
      wrapper.find(".input-override-grade input").exists()
    ).toBe(true);
  });

  it("editing a question's points updates the calculated grade and shows an unsaved-changes warning", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();
    await wrapper.vm.$nextTick();

    const pointsInput = wrapper.find('input[name="questionPoints"]');
    await pointsInput.setValue(3);

    expect(wrapper.vm.currentAttempt.calculatedGrade.grade).toBe(3);
    expect(wrapper.text()).toContain("Unsaved Changes");
  });

  it("saveExit persists submission + question scores and reports the changed attempt", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(wrapper.vm.currentAttempt.submissionId).toBe(900);
    await wrapper.find('input[name="questionPoints"]').setValue(3);

    const reportStepSpy = vi.spyOn(apiModule(), "reportStep");

    await wrapper.vm.saveExit();
    await flushPromises();

    expect(submissionService.updateSubmissions).toHaveBeenCalledWith(
      1, 10, 100, 500,
      expect.arrayContaining([
        expect.objectContaining({
          submissionId: 900,
          gradeOverridden: false
        }),
        expect.objectContaining({
          submissionId: 901,
          gradeOverridden: false
        })
      ])
    );
    expect(submissionService.updateQuestionSubmissions).toHaveBeenCalledWith(
      "1", "10", "100", "500", 900,
      expect.any(Array)
    );
    expect(reportStepSpy).toHaveBeenCalledWith({
      experimentId: "1",
      step: "student_submission",
      parameters: { submissionIds: "900" }
    });
    // each report regrades its attempt and sends the student's grade to the LMS, so the attempt
    // that wasn't changed isn't reported
    expect(reportStepSpy).toHaveBeenCalledTimes(1);
  });

  it("saveExit reports no attempt when nothing changed", async () => {
    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();
    await wrapper.vm.$nextTick();

    const reportStepSpy = vi.spyOn(apiModule(), "reportStep");

    await wrapper.vm.saveExit();
    await flushPromises();

    expect(submissionService.updateSubmissions).toHaveBeenCalled();
    expect(reportStepSpy).not.toHaveBeenCalled();
  });

  it("covers the page with the standard loading overlay while saving", async () => {
    let finishSave;
    submissionService.updateSubmissions.mockReturnValue(new Promise(resolve => { finishSave = resolve; }));

    const wrapper = mount();
    await flushPromises();
    await wrapper.vm.$nextTick();
    await flushPromises();
    await wrapper.vm.$nextTick();

    const saving = wrapper.vm.saveExit();
    await wrapper.vm.$nextTick();

    const overlay = wrapper.findComponent(PageLoading);
    expect(overlay.exists()).toBe(true);
    expect(overlay.props("message")).toBe("Saving submission grades. Please wait.");
    // no style overrides, so it keeps PageLoading's full-page, greyed-out backdrop like every other use
    expect(overlay.props("containerStyles")).toBe("");
    expect(overlay.props("spinnerStyles")).toBe("");

    finishSave({ status: 200 });
    await saving;
    await flushPromises();
  });
});
