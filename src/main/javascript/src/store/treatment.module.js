import { defineStore } from "pinia";

import { treatmentService } from "@/services";

export const treatment = defineStore("treatment", {
  state: () => ({
    treatments: [],
    treatment: null
  }),

  getters: {
    hasTreatment: state => Boolean(state.treatment),
    hasTreatments: state => state.treatments.length > 0
  },

  actions: {
    async createTreatment(payload) {
      try {
        const [, conditionId, assignmentId] = payload;

        // an assignment has one treatment per condition, so a cached one only counts if it's for
        // this condition too: matching on the assignment alone handed back another condition's
        // treatment when a second condition's was created in the same session
        const treat = this.treatments.find(
          t => t.assignmentId === assignmentId && t.conditionId === conditionId
        );

        if (treat) {
          this.treatment = treat;
          return { status: 200, data: treat };
        }

        const response = await treatmentService.create(...payload);

        if (response?.status !== 201) {
          return response;
        }

        const created = response?.data;
        this.treatment = created;
        this.upsertTreatment(created);

        return { status: response.status, data: created };
      } catch (error) {
        console.error("treatment/createTreatment | catch", error);

        return null;
      }
    },

    async updateTreatment(payload) {
      try {
        const response = await treatmentService.update(...payload);

        if (response?.status !== 201 && response?.status !== 200) {
          return response;
        }

        const treat = response?.data;

        this.treatment = treat;
        this.upsertTreatment(treat);

        return {
          status: response?.status,
          data: treat
        };
      } catch (error) {
        console.error("treatment/updateTreatment | catch", error);

        return null;
      }
    },

    async checkTreatment(payload) {
      try {
        const response =
          await treatmentService.fetchTreatment(...payload);

        return response
          ? {
              status: response.status,
              data: response.data
            }
          : null;
      } catch (error) {
        console.error("treatment/checkTreatment | catch", error);

        return null;
      }
    },

    resetTreatments() {
      this.treatments = [];
      this.treatment = null;
    },

    upsertTreatment(treat) {
      if (!treat?.treatmentId) {
        return;
      }

      const index = this.treatments.findIndex(
        item => item.treatmentId === treat.treatmentId
      );

      if (index >= 0) {
        this.treatments.splice(index, 1, treat);
      } else {
        this.treatments.push(treat);
      }
    }
  }
});
