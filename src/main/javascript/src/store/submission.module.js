import { defineStore } from "pinia";

import { submissionService } from "@/services";

// Guards fetchStudentResponse below against an out-of-order response overwriting a
// newer one - see the identical guard in assessment.module.js's fetchAssessment for
// the full reasoning. StudentSubmissionGrading.vue calls this once per attempt/
// submission switch, so switching attempts (or students) quickly enough that an
// earlier request resolves after a later one previously meant the grading page could
// end up showing an earlier attempt's (or no) response for the one actually selected.
let studentResponseRequestId = 0;

export const submission = defineStore("submission", {
  state: () => ({
    submissions: [],
    submission: null,
    studentResponse: null,
    questionSubmissions: [],
    files: []
  }),

  getters: {
    hasSubmissions: state => state.submissions.length > 0,
    hasFiles: state => state.files.length > 0
  },

  actions: {
    async fetchSubmissions(payload) {
      try {
        const { data } = await submissionService.getAll(...payload);

        // a failed HTTP response resolves to an error object (e.g. {status, error}) rather than
        // throwing, so an array check is needed here to catch that case as a failure too - without
        // it, this.submissions ends up non-array and callers doing this.submissions.find(...)/
        // .map(...) throw "submissions.find is not a function"
        if (!Array.isArray(data)) {
          console.error(
            "submissions/fetchSubmissions | non-array response",
            { data }
          );

          this.submissions = [];

          return [];
        }

        this.submissions = data;

        return data;
      } catch (error) {
        console.error(
          "submissions/fetchSubmissions | catch",
          error
        );

        return [];
      }
    },

    async fetchSubmission(payload) {
      try {
        const { data } =
          await submissionService.getSubmission(...payload);

        this.submission = data;

        return data;
      } catch (error) {
        console.error(
          "submissions/fetchSubmission | catch",
          error
        );

        return null;
      }
    },

    async updateSubmission(payload) {
      try {
        return await submissionService.updateSubmission(...payload);
      } catch (error) {
        console.error(
          "submissions/updateSubmission | catch",
          {
            error,
            state: this.$state
          }
        );

        return null;
      }
    },

    async updateSubmissions(payload) {
      try {
        return await submissionService.updateSubmissions(...payload);
      } catch (error) {
        console.error(
          "submissions/updateSubmissions | catch",
          {
            error,
            state: this.$state
          }
        );

        return null;
      }
    },

    async fetchStudentResponse(payload) {
      const requestId = ++studentResponseRequestId;

      try {
        const { data } =
          await submissionService.studentResponse(...payload);

        // a stale response still goes back to its caller, which stores it on the
        // attempt it was fetched for, but it must not replace the newer shared state
        if (requestId !== studentResponseRequestId) {
          return data;
        }

        this.studentResponse = data;

        return data;
      } catch (error) {
        console.error(
          "submissions/fetchStudentResponse | catch",
          error
        );

        return null;
      }
    },

    async fetchQuestionSubmissions(payload) {
      try {
        const { data } =
          await submissionService.getQuestionSubmissions(...payload);

        // see fetchSubmissions: a failed HTTP response resolves to a non-array error object
        // rather than throwing, so it must be caught here too
        if (!Array.isArray(data)) {
          console.error(
            "submissions/fetchQuestionSubmissions | non-array response",
            { data }
          );

          this.questionSubmissions = [];

          return [];
        }

        this.questionSubmissions = data;

        return data;
      } catch (error) {
        console.error(
          "submissions/fetchQuestionSubmissions | catch",
          error
        );

        return [];
      }
    },

    async createQuestionSubmissions(payload) {
      try {
        return await submissionService.createQuestionSubmissions(
          ...payload
        );
      } catch (error) {
        console.error(
          "submissions/createQuestionSubmissions | catch",
          {
            error,
            state: this.$state
          }
        );

        return null;
      }
    },

    async updateQuestionSubmissions(payload) {
      try {
        return await submissionService.updateQuestionSubmissions(
          ...payload
        );
      } catch (error) {
        console.error(
          "submissions/updateQuestionSubmissions | catch",
          {
            error,
            state: this.$state
          }
        );

        return null;
      }
    },

    async createAnswerSubmissions(payload) {
      try {
        return await submissionService.createAnswerSubmissions(
          ...payload
        );
      } catch (error) {
        console.error(
          "submissions/createAnswerSubmissions | catch",
          {
            error,
            state: this.$state
          }
        );

        return null;
      }
    },

    async updateAnswerSubmission(payload) {
      try {
        return await submissionService.updateAnswerSubmission(
          ...payload
        );
      } catch (error) {
        console.error(
          "submissions/updateAnswerSubmission | catch",
          {
            error,
            state: this.$state
          }
        );

        return null;
      }
    },

    clearQuestionSubmissions() {
      this.questionSubmissions = [];

      return Promise.resolve([]);
    },

    async downloadAnswerFileSubmission(payload) {
      try {
        return await submissionService.downloadAnswerFileSubmission(
          ...payload
        );
      } catch (error) {
        console.error(
          "submissions/downloadAnswerFileSubmission | catch",
          {
            error,
            state: this.$state
          }
        );

        return null;
      }
    },

    addFile({ file, name, questionId, submissionId }) {
      const item = { file, name, questionId, submissionId };

      const index = this.files.findIndex(
        f =>
          f.questionId === questionId &&
          f.submissionId === submissionId
      );

      if (index >= 0) {
        this.files.splice(index, 1, item);
      } else {
        this.files.push(item);
      }
    },

    clearFile({ questionId, submissionId }) {
      this.files = this.files.filter(
        f =>
          !(f.questionId === questionId && f.submissionId === submissionId)
      );
    },

    clearFiles() {
      this.files = [];
    },

    resetSubmissions() {
      this.submissions = [];
      this.submission = null;
      this.studentResponse = null;
      this.questionSubmissions = [];
      this.files = [];
    }
  }
});
