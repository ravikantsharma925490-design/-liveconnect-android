export interface ReportCategoryOption {
  id: string;
  label: string;
  description: string;
  severity: 'standard' | 'high' | 'critical';
  suggestedRule: string;
}

export const USER_REPORT_CATEGORIES: ReportCategoryOption[] = [
  { id: 'spam', label: 'Spam or Unwanted Messages', description: 'Promotions, repetitive messages, or unsolicited links.', severity: 'standard', suggestedRule: 'Anti-Spam Policy' },
  { id: 'harassment', label: 'Harassment or Bullying', description: 'Targeted insults, intimidation, or repeated unwanted contact.', severity: 'high', suggestedRule: 'Harassment Policy' },
  { id: 'hate_speech', label: 'Hate Speech or Discrimination', description: 'Slurs or attacks targeting protected groups.', severity: 'high', suggestedRule: 'Hate Speech Policy' },
  { id: 'nudity_sexual', label: 'Nudity or Sexual Content', description: 'Non-consensual or inappropriate sexually explicit media.', severity: 'high', suggestedRule: 'Adult Content Policy' },
  { id: 'impersonation', label: 'Fake Account or Impersonation', description: 'Pretending to be another person, creator, or staff member.', severity: 'high', suggestedRule: 'Authenticity Policy' },
  { id: 'scam_fraud', label: 'Scam, Phishing, or Fraud', description: 'Financial deception, credential theft, or advance-fee scams.', severity: 'critical', suggestedRule: 'Zero Tolerance Fraud' },
  { id: 'violence_threats', label: 'Violence or Physical Threats', description: 'Threats of harm, weapon violence, or self-harm promotion.', severity: 'critical', suggestedRule: 'Zero Tolerance Safety' },
  { id: 'child_safety', label: 'Child Safety Concern', description: 'Suspected underage presence or exploitation risk.', severity: 'critical', suggestedRule: 'Zero Tolerance Child Safety' },
  { id: 'underage', label: 'Underage User', description: 'Account appears to belong to someone under 18.', severity: 'high', suggestedRule: '18+ Eligibility Policy' },
  { id: 'privacy_violation', label: 'Privacy Violation / Doxxing', description: 'Sharing private phone numbers, addresses, or photos without consent.', severity: 'high', suggestedRule: 'Privacy Protection Policy' },
  { id: 'abusive_calls', label: 'Abusive Audio or Video Calls', description: 'Nuisance ringing or inappropriate behavior during calls.', severity: 'high', suggestedRule: 'Call Conduct Policy' },
  { id: 'other', label: 'Other Policy Violation', description: 'Another concern requiring moderator review.', severity: 'standard', suggestedRule: 'Community Guidelines' }
];
