package edu.iu.terracotta.dao.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import edu.iu.terracotta.connectors.generic.dao.entity.UuidAwareEntity;

@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@Table(name = "terr_question_submission")
public class QuestionSubmission extends UuidAwareEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long questionSubmissionId;

    private Float calculatedPoints;
    private Float alteredGrade;

    @Builder.Default
    @OneToMany(
        mappedBy = "questionSubmission",
        orphanRemoval = true
    )
    private List<QuestionSubmissionComment> questionSubmissionComments = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "questionSubmission")
    private List<AnswerMcSubmissionOption> answerMcSubmissionOptions = new ArrayList<>();

    @ManyToOne(optional = false)
    @JoinColumn(
        name = "submission_submission_id",
        nullable = false
    )
    private Submission submission;

    @ManyToOne(optional = false)
    @JoinColumn(
        name = "question_question_id",
        nullable = false
    )
    private Question question;

}
